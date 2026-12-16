# SplitTimeZone CLI 1.1.0

Extract the complete native archive into a new folder. Keep runtime/ beside the launcher.
Check its SHA-256 against the release before running. Update by extracting into another
folder and switching launchers. Keep personal profiles outside both directories.
No service, installation, administrator privileges or global Node installation required.

PowerShell

    .\splittimezone.cmd --version
    .\splittimezone.cmd check .\rules.example.json --json
    .\splittimezone.cmd explain .\rules.example.json web.example.org --snapshot .\snapshot.example.json

Linux and macOS

    ./splittimezone check rules.example.json
    ./splittimezone explain rules.example.json local.example.org --json
    ./splittimezone explain rules.example.json web.example.org --snapshot snapshot.example.json --json

Run from source with Node 24.12+ using `node portable/cli.mjs` in place of the launcher.
Local commands only read their input files. The JSON schemas describe the structures.
The importer also checks normalized names, duplicates and references. Prefer ASCII
Punycode for portable profiles because browsers and Java use different IDNA versions.
The longest matching domain suffix wins. DIRECT and unmatched names keep SYSTEM.
The example snapshot is fictional. Its age is evaluated as recorded, never as live proof.
Only same-generation matched evidence under 300 seconds with a known zone qualifies.

Preview a migration

    ./splittimezone migrate domains.txt
    ./splittimezone migrate domains.txt --json

Use a UTF-8 list with one domain per line. Review the output before saving it to
a new file. Plain output is a v1 profile with exit A. With --json it is in the
profile field of the result object. Duplicate names and empty lists are rejected.
No profile or pairing is copied automatically. Do not share the output publicly.

Optional network check

    ./splittimezone probe A --sources sources.example.json --json

Replace placeholders with 2–5 trusted HTTPS origins returning a JSON string field
`zone` or `timezone`. Only probe contacts them. They see your IP. No redirects.
A is a label selecting sources. The OS routes these requests. Even agreeing replies
cannot establish a browser tab's path, QUIC behavior or a change to its clock.
No result is saved. Never put credentials in the file or in arguments.

Exit codes are 0 for a valid command with a decision, 2 for invalid input,
3 for missing or rejected evidence, 4 for a failed or conflicting probe.
`--json` writes a single object with schema, source, route, zone and reason.
An explanation includes the winning rule, which can reveal part of a private domain.
