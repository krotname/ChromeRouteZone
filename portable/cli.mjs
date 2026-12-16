#!/usr/bin/env node
import {readFileSync, statSync} from 'node:fs';
import {profile, snapshot, explain, routeName, validZone, migrate} from './policy.ts';

export const version='1.1.0';
const help='splittimezone check rules.json | migrate domains.txt | explain rules.json HOST [--snapshot state.json] | probe ROUTE --sources sources.json [--json]';
function text(file) {
    const stat=statSync(file);
    if (!stat.isFile() || stat.size>16777216) throw Error();
    return readFileSync(file,'utf8').replace(/^\uFEFF/,'');
}
const read=file=>JSON.parse(text(file));
export function sources(raw, route) {
    if (!routeName(route) || !raw || !Object.hasOwn(raw,route)) throw Error();
    const list=raw[route];
    if (!Array.isArray(list) || list.length<2 || list.length>5) throw Error();
    const urls=list.map(s=>{
        if (typeof s!=='string') throw Error();
        const u=new URL(s);
        if (u.protocol!=='https:' || u.username || u.password || u.search || u.hash) throw Error();
        return u;
    });
    if (new Set(urls.map(u=>u.origin)).size!==urls.length) throw Error();
    return urls;
}
export async function probe(urls, request=fetch, timeout=8000) {
    const stop=new AbortController();
    const timer=setTimeout(()=>stop.abort(),timeout);
    try {
        const answers=await Promise.all(urls.map(async url=>{
            const response=await request(url,{signal:stop.signal,redirect:'error',credentials:'omit',
                headers:{accept:'application/json'}});
            if(!response.ok) throw Error();
            let raw='';
            const decoder=new TextDecoder();
            for await (const chunk of response.body) {
                raw+=decoder.decode(chunk,{stream:true});
                if(raw.length>16384) throw Error();
            }
            const {zone,timezone}=JSON.parse(raw+decoder.decode());
            const z=zone??timezone;
            if(typeof z!=='string' || !validZone(z)) throw Error();
            return z;
        }));
        return new Set(answers).size===1 ? {zone:answers[0],reason:'observed'} : {reason:'conflict'};
    } catch {
        return {reason:stop.signal.aborted?'timeout':'unavailable'};
    } finally {clearTimeout(timer); stop.abort();}
}
export async function run(args, request=fetch) {
    const [cmd,file,...rest]=args.filter(x=>x!=='--json');
    const out={schema:1,source:'local',route:null,zone:null,reason:'invalid_input'};
    const result=(code,fields)=>({code,output:{...out,...fields}});
    try {
        if([undefined,'--help','--version'].includes(cmd) && file===undefined)
            return result(0,{reason:cmd==='--version'?'version':'help',version,help});
        if(cmd==='migrate' && file && !rest.length) {
            const next=migrate(text(file));
            if (!next.rules.length) throw Error();
            return result(0,{reason:'preview',profile:next});
        }
        if(cmd==='probe' && rest.length===2 && rest[0]==='--sources') {
            out.source='probe';
            const urls=sources(read(rest[1]),file);
            const observed=await probe(urls,request);
            return result(observed.zone?0:4,{...observed,route:file});
        }
        if(cmd==='check' && !rest.length || cmd==='explain' &&
            (rest.length===1 || rest.length===3 && rest[1]==='--snapshot')) {
            out.reason='invalid_config';
            const config=profile(read(file));
            if(cmd==='check') return result(0,{reason:'valid'});
            let data;
            if(rest.length===3) {
                out.source='snapshot'; out.reason='invalid_snapshot';
                data=snapshot(read(rest[2]));
            }
            out.reason='invalid_host';
            const d=explain(config,rest[0],data);
            return result(['unmatched','direct','verified'].includes(d.reason)?0:3,d);
        }
    } catch { /* Never echo filenames, IPs, URLs or transport errors. */ }
    return result(2,{});
}
if(import.meta.main) {
    const args=process.argv.slice(2);
    const {code,output}=await run(args);
    process.exitCode=code;
    if(args.includes('--json')) console.log(JSON.stringify(output));
    else if(output.profile) console.log(JSON.stringify(output.profile,null,2));
    else if(output.reason==='help') console.log(help);
    else if(output.version) console.log(output.version);
    else (code===2 || code===4?console.error:console.log)(
        [output.source,output.route,output.zone,output.reason,output.rule].filter(Boolean).join(' · '));
}
