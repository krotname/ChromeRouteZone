import assert from 'node:assert/strict';
import {readFileSync, writeFileSync, mkdtempSync, rmSync} from 'node:fs';
import {execFileSync,spawnSync} from 'node:child_process';
import {tmpdir} from 'node:os';
import {join,resolve} from 'node:path';
import {symlinkSync} from 'node:fs';
import {preview,profile,Session,domain,migrate,snapshot,explain} from '../portable/policy.ts';
import {run,probe,sources} from '../portable/cli.mjs';

const doc=readFileSync('openspec/changes/expand-client-platforms/conformance.md','utf8');
const fixture=JSON.parse(doc.split('\x60\x60\x60json')[1].split('\x60\x60\x60')[0]);
const base=profile(fixture.config);
const tmp=mkdtempSync(join(tmpdir(),'Split время '));
const path=join(tmp,'rules.json'), state=join(tmp,'state.json');
const java=(cmd)=>process.env.JAVA_HOME?join(process.env.JAVA_HOME,'bin',cmd+(process.platform==='win32'?'.exe':'')):cmd;
const lines=[], expected=[];
function command(args,code) {
    const res=spawnSync(process.execPath,['portable/cli.mjs',...args,'--json'],{encoding:'utf8',timeout:15000});
    assert.equal(res.status,code,res.stderr+res.stdout);
    const o=JSON.parse(res.stdout);
    assert.equal(o.schema,1);
    return o;
}
try {
    const alias=join(tmp,'alias');
    symlinkSync(resolve('portable'),alias,process.platform==='win32'?'junction':'dir');
    assert.equal(execFileSync(process.execPath,[join(alias,'cli.mjs'),'--version'],
        {encoding:'utf8',timeout:15000}).trim(),'1.1.0');
    assert.equal(fixture.cases.length,17);
    for (const rules of [base.rules,base.rules.toReversed()]) {
        const p=profile({...base,rules});
        for (const c of fixture.cases) {
            const data=structuredClone(fixture.snapshot);
            for(const [key,value] of Object.entries(c.set??{})) {
                const [route,k]=key.split('.');
                if (value===null) delete data.exits[route];
                else data.exits[route][k]=value;
            }
            for(let i=0;i<2;i++) {
                const d=explain(p,c.host,snapshot(data));
                assert.deepEqual([d.route,d.zone,d.reason],c.expect,c.id);
                expected.push(c.expect.join(','));
                lines.push([p.routes.join(','),rules.map(r=>r.domain+'='+r.route).join(','),c.host,data.generation,
                    ...Object.entries(data.exits).map(([name,e])=>[name,e.generation,e.ageSec,e.path,e.zone].join(','))].join('\t'));
            }
        }
    }
    execFileSync(java('javac'),['-encoding','UTF-8','-d',tmp,'src/RoutePolicy.java','tests/PolicyTest.java']);
    const result=execFileSync(java('java'),['-cp',tmp,'io.github.krotname.splittimezone.PolicyTest'],
        {input:lines.join('\n')+'\n',encoding:'utf8'});
    assert.deepEqual(result.trim().split(/\r?\n/),expected);
    console.log('R01-R17: 68/68 identical decisions in Java and TypeScript');

    for(const invalid of [{...base,version:2},{...base,rules:[...base.rules,{domain:'Example.org.',route:'A'}]},
        {...base,rules:[{domain:'a.test',route:'X'}]}])assert.throws(()=>preview(base,invalid));
    assert.deepEqual(profile(fixture.config),base);
    assert.equal(preview(base,migrate('Example.org.')).changes.length,2);
    let now=0;
    const s=new Session(base,()=>now);
    s.reset(true);
    const host='example.org';
    for(const route of base.routes)s.accept(s.begin(route),'matched','America/New_York');
    const old=s.begin('A');
    s.accept(s.begin('A'),'changed_ip');
    assert(!s.accept(old,'matched','UTC'));
    assert.equal(s.decide(host).reason,'changed_ip');
    s.accept(s.begin('A'),'matched','America/Chicago');
    assert.equal(s.decide(host).zone,'America/Chicago');
    assert.equal(s.decide('media.'+host).zone,'America/New_York');
    assert.equal(s.decide('home.'+host).reason,'direct');
    for(const transition of ['network','profile','rules']) {
        const ticket=s.begin('A');
        s.reset(false);
        assert(!s.begin('A'));
        s.reset(true,base);
        assert(!s.accept(ticket,'matched','UTC'),transition);
    }
    s.accept(s.begin('A'),'matched','UTC');
    now=299999;
    s.begin('A');
    assert.equal(s.decide(host).zone,'UTC');
    now=301000;
    assert.equal(s.decide(host).reason,'expired');
    for (const path of ['conflict','unknown','matched']) {
        s.accept(s.begin('A'),path,'America/Chicago');
        assert.equal(s.decide(host).zone,path==='matched'?'America/Chicago':'SYSTEM');
    }
    assert.equal(domain('bücher.example'),'xn--bcher-kva.example');
    for(const invalid of ['example.org..','evil@a.org','about:blank','chrome://settings','127.0.0.1'])assert.throws(()=>domain(invalid));
    console.log('S01-S06: model checks passed');

    writeFileSync(path,'\uFEFFExample.org.\r\nsub.example.org');
    assert.deepEqual(command(['migrate',path],0).profile,migrate('example.org\nsub.example.org'));
    assert.equal(readFileSync(path,'utf8'),'\uFEFFExample.org.\r\nsub.example.org');
    for (const invalid of ['', 'example.org\nEXAMPLE.ORG.', 'https://a.test']) {
        writeFileSync(path,invalid);
        assert.equal(command(['migrate',path],2).reason,'invalid_input');
    }
    writeFileSync(path,JSON.stringify(base));
    writeFileSync(state,JSON.stringify(fixture.snapshot));
    let networkCalls=0;
    const denied=()=>{networkCalls++;throw Error('offline')};
    assert.equal((await run(['check',path],denied)).code,0);
    assert.equal((await run(['explain',path,host],denied)).code,3);
    assert.equal((await run(['explain',path,'home.'+host,'--snapshot',state],denied)).code,0);
    assert.equal(networkCalls,0);
    assert.equal(command(['check',path],0).reason,'valid');
    assert.equal(command(['explain',path,host],3).reason,'missing');
    assert.equal(command(['explain',path,'home.'+host],0).reason,'direct');
    assert.equal(command(['explain',path,'media.'+host,'--snapshot',state],0).zone,'America/Chicago');
    assert.equal(command(['check',state],2).reason,'invalid_config');
    writeFileSync(state,JSON.stringify({A:['https://a.example/time','https://b.example/time']}));
    assert.throws(()=>sources({A:['http://foo','https://bar']},'A'));
    const reply=zone=>new Response(JSON.stringify({zone,ip:'not-for-output'}));
    const args=['probe','A','--sources',state];
    const success=await run(args,async()=>reply('UTC'));
    assert.equal(success.code,0);
    assert(!JSON.stringify(success).includes('not-for-output'));
    assert.equal((await run(args,async u=>reply(u.hostname==='a.example'?'UTC':'America/Chicago'))).code,4);
    const timed=await probe(['test'],(_,o)=>new Promise((_,reject)=>o.signal.addEventListener('abort',reject)),10);
    assert.equal(timed.reason,'timeout');
    console.log('CLI: UTF-8 paths, 0/2/3/4, offline probes, conflicts and timeout passed');
} finally {rmSync(tmp,{recursive:true,force:true});}
