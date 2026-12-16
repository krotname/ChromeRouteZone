// No network or storage access. A snapshot describes the caller's evidence.
export type Rule = {domain:string, route:string};
export type Profile = {version:1, routes:string[], rules:Rule[]};
export type Path = 'matched'|'changed_ip'|'conflict'|'unknown';
export type Evidence = {generation:number, ageSec:number, path:Path, zone:string};
export type Snapshot = {generation:number, exits:Record<string,Evidence>};
type Ticket = {route:string, generation:number, revision:number};

function requireValue(ok:unknown): asserts ok {
    if (!ok) throw new Error('invalid_config');
}
function object(value:unknown): asserts value is Record<string,unknown> {
    requireValue(value && typeof value === 'object' && !Array.isArray(value));
}
function exact(value:unknown, keys:string): asserts value is Record<string,unknown> {
    object(value);
    requireValue(Object.keys(value).length === keys.split(' ').length && keys.split(' ').every(key => Object.hasOwn(value,key)));
}
function natural(n:unknown): n is number {
    return typeof n === 'number' && Number.isSafeInteger(n) && n >= 0;
}
export function routeName(s:unknown): s is string {
    return typeof s === 'string' && /^[a-zA-Z][a-zA-Z0-9_-]{0,63}$/.test(s)
        && s !== 'DIRECT' && s !== 'NONE';
}
export function domain(input:unknown): string {
    requireValue(typeof input === 'string' && input.length <= 1024 &&
        !/[\x00-\x20\x7f/:\\?#@%[\]]/.test(input));
    // URL implements the browser's IDNA processing. Reject numeric addresses.
    const host = new URL('https://' + input).hostname.replace(/\.$/, '');
    const parts = host.split('.');
    requireValue(parts.length > 1 && host.length <= 253 && !/^\d+$/.test(parts.at(-1)!) &&
        parts.every(p => /^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$/.test(p)));
    return host;
}
export function profile(raw:unknown):Profile {
    object(raw);
    exact(raw,'routes rules version');
    requireValue(raw.version === 1 && Array.isArray(raw.routes) && Array.isArray(raw.rules));
    const routes = raw.routes.slice();
    requireValue(routes.length <= 256 && routes.every(routeName) &&
        new Set(routes).size === routes.length && raw.rules.length <= 100000);
    const seen = new Set<string>();
    const rules = raw.rules.map(rule => {
        exact(rule,'domain route');
        const name = domain(rule.domain);
        requireValue(!seen.has(name) && (rule.route === 'DIRECT' || typeof rule.route === 'string' && routes.includes(rule.route)));
        seen.add(name);
        return {domain:name, route:rule.route as string};
    });
    return {version:1, routes, rules};
}
export function snapshot(raw:unknown):Snapshot {
    object(raw);
    exact(raw,'exits generation');
    object(raw.exits);
    requireValue(natural(raw.generation));
    for (const [key,e] of Object.entries(raw.exits)) {
        object(e);
        exact(e,'ageSec generation path zone');
        requireValue(routeName(key) && natural(e.ageSec) && natural(e.generation) &&
            typeof e.zone === 'string' && typeof e.path === 'string' &&
            ['matched','unknown','conflict','changed_ip'].includes(e.path));
    }
    return structuredClone(raw) as Snapshot;
}
export function validZone(zone:string):boolean {
    if (!/^[A-Za-z][A-Za-z0-9_+./-]*$/.test(zone) || zone.length > 96) return false;
    try {
        new Intl.DateTimeFormat('en',{timeZone:zone});
        return true;
    } catch { return false; }
}
export function explain(config:Profile, host:string, data?:Snapshot) {
    const name = domain(host);
    let best:Rule|undefined;
    for (const rule of config.rules) {
        if ((!best || best.domain.length < rule.domain.length) &&
            (name === rule.domain || name.endsWith('.'+rule.domain))) best=rule;
    }
    const route = best?.route ?? 'NONE';
    const result = (reason:string,zone='SYSTEM') => ({route,zone,reason,rule:best?.domain ?? null});
    if (!best) return result('unmatched');
    if (route === 'DIRECT') return result('direct');
    if (!data || !Object.hasOwn(data.exits,route)) return result('missing');
    const e = data.exits[route];
    if (e.generation !== data.generation) return result('stale');
    if (e.path === 'changed_ip' || e.path === 'conflict') return result(e.path);
    if (e.path !== 'matched') return result('unconfirmed');
    if (e.ageSec >= 300) return result('expired');
    return validZone(e.zone) ? result('verified',e.zone) : result('unknown_zone');
}
export function preview(before:Profile, input:unknown) {
    const next = profile(input);
    const byName = (p:Profile)=>new Map(p.rules.map(r=>[r.domain,r.route]));
    const a=byName(before), b=byName(next);
    const changes=[...new Set([...a.keys(),...b.keys()])].filter(k=>a.get(k)!==b.get(k))
        .map(domain=>({domain,from:a.get(domain)??null,to:b.get(domain)??null}));
    return {next,changes};
}
export function migrate(text:string):Profile {
    return profile({version:1,routes:['A'],rules:text.split(/\r?\n/).map(s=>s.trim())
        .filter(Boolean).map(domain=>({domain,route:'A'}))});
}

// Inject a monotonic clock which includes suspend time. On platforms without
// one, invalidate the generation on resume instead of restoring estimates.
export class Session {
    private config:Profile;
    private clock:()=>number;
    private generation=0;
    private revisions=new Map<string,number>();
    private records=new Map<string,{time:number,path:Path,zone:string}>();
    private active=false;
    constructor(config:Profile,clock:()=>number) {
        this.config=profile(config);
        this.clock=clock;
    }
    reset(active:boolean,config:Profile=this.config) {
        this.config=profile(config);
        this.generation++;
        this.active=active;
        this.revisions.clear();
        this.records.clear();
    }
    begin(route:string):Ticket|undefined {
        if (!this.active || !this.config.routes.includes(route)) return;
        const revision=(this.revisions.get(route)??0)+1;
        this.revisions.set(route,revision);
        return {route,revision,generation:this.generation};
    }
    accept(t:Ticket,path:Path,zone='') {
        if (t.generation!==this.generation || t.revision!==this.revisions.get(t.route)) return false;
        this.revisions.set(t.route,t.revision+1);
        this.records.set(t.route,{time:this.clock(),path,zone});
        return true;
    }
    decide(host:string) {
        const exits:Snapshot['exits']=Object.create(null);
        for (const [key,e] of this.records) {
            const age=this.clock()-e.time;
            exits[key]={generation:this.generation,path:e.path,zone:e.zone,
                ageSec:Number.isFinite(age) && age>=0 ? Math.floor(age/1000) : 300};
        }
        return explain(this.config,host,{generation:this.generation,exits});
    }
}
