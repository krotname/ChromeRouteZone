import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';

for(const family of ['chrome','firefox','safari']){
    const path='../build/'+family+'/';
    const read=name=>readFileSync(new URL(path+name,import.meta.url),'utf8');
    const manifest=JSON.parse(read('manifest.json'));
    assert.deepEqual(manifest.permissions,['activeTab','scripting','storage']);
    assert.equal(manifest.incognito,family==='safari'?undefined:'not_allowed');
    for(const [size,name] of Object.entries(manifest.icons)){
        const bytes=readFileSync(new URL(path+name,import.meta.url));
        assert.equal(bytes.readUInt32BE(16),Number(size));
        assert.equal(bytes.readUInt32BE(20),Number(size));
    }
    for(const field of ['host_permissions','content_scripts','background','optional_permissions'])
        assert(!Object.hasOwn(manifest,field));
    assert.doesNotMatch(read('popup.mjs')+read('policy.mjs'),/\b(fetch|WebSocket|XMLHttpRequest|sendBeacon|innerHTML)\b/);
    // In-memory API doubles only. No real browser, accounts, or extensions are driven here.
    const fields=new Map([...read('popup.html').matchAll(/id="(\w+)"/g)].map(m=>[m[1],{}]));
    const el=id=>fields.get(id);
    el('snapshot').value='';
    let current={id:5,incognito:false,url:'https://sub.example.org/private?q=secret'};
    let saved={},calls=0;
    const api={
        tabs:{query:async()=>[current]},
        scripting:{executeScript:async({target,func})=>{
            calls++;
            assert.deepEqual(target,{tabId:5,frameIds:[0]});
            return [{result:func()}];
        }},
        storage:{local:{get:async()=>structuredClone(saved),set:async config=>{saved=structuredClone(config)}}}
    };
    globalThis[family==='firefox'?'browser':'chrome']=api;
    globalThis.document={getElementById:el,documentElement:{}};
    globalThis.location=new URL(current.url);
    await import(path+'popup.mjs');
    assert.equal(calls,1);
    assert.deepEqual(saved,{});
    el('rules').value='example.org';
    el('legacy').checked=true;
    await el('preview').onclick();
    assert.deepEqual(saved,{});
    await el('save').onclick();
    assert.deepEqual(saved,{rules:{version:1,routes:['A'],rules:[{domain:'example.org',route:'A'}]}});
    el('snapshot').value=JSON.stringify({generation:1,exits:{A:{generation:1,ageSec:1,path:'matched',zone:'America/New_York'}}});
    await el('inspect').onclick();
    assert.match(el('expected').textContent,/America\/New_York/);
    assert.equal(el('match').textContent,'example.org → A');
    const before=structuredClone(saved);
    el('rules').value='{"version":2}';
    await el('preview').onclick();
    assert(el('save').disabled);
    await el('save').onclick();
    assert.deepEqual(saved,before);
    current={...current,incognito:true};
    await el('inspect').onclick();
    current={...current,incognito:undefined};
    await el('inspect').onclick();
    current={id:6,incognito:false,url:'about:config'};
    await el('inspect').onclick();
    assert.equal(calls,2);
    assert.deepEqual(saved,before);
    // Exercise a late navigation while storage is still busy, including a privacy change.
    const tab={id:5,incognito:false,url:'https://sub.example.org/private?q=secret'};
    const getRules=api.storage.local.get;
    function unavailable(){
        assert.equal(el('clock').textContent,'—');
        assert.equal(el('expected').textContent,'');
        assert(!el('match').textContent.includes('example.org'));
        assert(!el('inspect').disabled);
        assert.deepEqual(saved,before);
    }
    for(const changed of [{id:9},{incognito:true},{incognito:undefined},{url:'https://example.net/'}]){
        current=tab;
        api.storage.local.get=async()=>{
            current={...tab,...changed};
            return getRules();
        };
        await el('inspect').onclick();
        unavailable();
    }
    api.storage.local.get=getRules;
    current=tab;
    const execute=api.scripting.executeScript;
    api.scripting.executeScript=async()=>{ throw new Error('site access revoked') };
    await el('inspect').onclick();
    unavailable();
    api.scripting.executeScript=execute;
    await el('inspect').onclick();
    assert.equal(el('match').textContent,'example.org → A');
    assert(!JSON.stringify(saved).includes('private'));
    assert.deepEqual(saved,before);
    delete globalThis[family==='firefox'?'browser':'chrome'];
    console.log(family,'manifest and simulated local import, read, denial passed');
}
