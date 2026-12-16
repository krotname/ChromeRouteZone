"""Offline validation. Input: idle samples and separate idle/browsing ABBA series."""
import json
import sys
from statistics import mean


def require(value):
    if not value:
        raise ValueError("invalid or incomplete measurement")


def report(data):
    def number(n):
        return type(n) in (float, int) and 0 <= n < float("inf")

    for key in ("model", "os", "chrome", "app", "mode", "brightness", "signal"):
        require(str(data[key]).strip() and data[key] is not None)
    require(data["mode"] in ("wireless", "magisk"))
    states = {(s, screen) for s in ("away", "background", "closed") for screen in ("on", "off")}
    for row in data["idle"]:
        key = row["state"], row["screen"]
        require(key in states and row["seconds"] >= 600)
        states.remove(key)
        for counter in ("cycles", "requests"):
            a, b = row[counter]
            require(type(a) is int and a >= 0 and a == b)
    require(not states)
    results = {}
    for workload in ("idle", "browsing"):
        rows = data[workload + "ABBA"]
        require(len(rows) == 4 and len({r["seconds"] for r in rows}) == 1)
        rates = []
        for r, active in zip(rows, (True, False, False, True)):
            require(r["enabled"] is active and r["powered"] is False)
            start, end = r["charge_uAh"]
            seconds = r["seconds"]
            require(all(number(v) for v in (seconds, start, end)) and seconds > 0 and start >= end > 0)
            rates.append((start - end) * 3.6 / seconds)
        on, off = rates[::3], rates[1:3]
        delta = mean(on) - mean(off)
        results[workload] = dict(seconds=seconds, rates_mAh_per_hour=rates, delta_mAh_per_hour=delta,
                                 spread_on=abs(on[0]-on[1]), spread_off=abs(off[0]-off[1]),
                                 overlapping_ranges=max(min(on),min(off)) <= min(max(on),max(off)))
    return results


def test():
    data = dict(model="fixture", os="fixture", chrome="fixture", app="fixture", mode="wireless",
                brightness=40, signal=-60)
    data["idle"] = [dict(state=s, screen=screen, seconds=600, cycles=[1, 1], requests=[2, 2])
                    for s in ("away", "background", "closed") for screen in ("on", "off")]
    for key in ("idleABBA", "browsingABBA"):
        data[key] = [dict(enabled=active, seconds=900, charge_uAh=[100000, 99000], powered=False)
                     for active in (True, False, False, True)]
    result = report(data)
    assert result["idle"]["rates_mAh_per_hour"] == [4]*4 and result["idle"]["overlapping_ranges"]
    for row, field, bad in [(data["idle"][0], "cycles", [1, 2]), (data["idleABBA"][0], "powered", True),
                            (data["browsingABBA"][3], "enabled", False)]:
        old = row[field]
        row[field] = bad
        try:
            report(data)
        except ValueError:
            pass
        else:
            raise AssertionError("invalid measurement accepted")
        row[field] = old
    print("Power report: synthetic fixtures only, no battery measurement")


if __name__ == "__main__":
    if len(sys.argv) == 1:
        test()
    else:
        with open(sys.argv[1], encoding="utf8") as source:
            print(json.dumps(report(json.load(source)), indent=2))
