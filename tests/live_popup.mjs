// Test copy only. Report aggregate assertions solely to the harness on loopback.
import './popup.mjs';
const ext=globalThis.browser??globalThis.chrome;
const base='http://127.0.0.1:PORTNUMBER/';
const el=id=>document.getElementById(id);
const metrics=[];
const delay=ms=>new Promise(resolve=>setTimeout(resolve,ms));
const check=(ok,msg)=>{if(!ok)throw Error(msg)};
async function run(){
    const assertFits=name=>{
        const b=document.body;
        metrics.push([name,b.offsetWidth,b.offsetHeight,b.scrollWidth]);
        check(b.offsetHeight<=580 && b.scrollWidth<=b.offsetWidth+1,'oversize '+name);
    };
    const openTab=async host=>{
        let t=await ext.tabs.create({url:'http://'+host+':PORTNUMBER/clock',active:true});
        for(let i=0;i<60;i++){
            await delay(100);
            const current=await ext.tabs.get(t.id);
            if(current.status==='complete')return t.id;
        }
        throw Error('navigation timed out');
    };
    check(!Object.keys(await ext.storage.local.get(null)).length,'profile is not isolated');
    // Storage key order differs between extension engines.
    const normalized=value=>JSON.stringify(value,(_,data)=>data && data.constructor===Object?
        Object.fromEntries(Object.entries(data).sort(([a],[b])=>a.localeCompare(b))):data);
    assertFits('denied');
    check(el('clock').textContent==='—','internal page');
    el('rulesTab').click();
    const rules={version:1,routes:['A','B'],rules:[
        {domain:'a.localhost',route:'A'},{domain:'b.localhost',route:'B'},
        {domain:'direct.localhost',route:'DIRECT'}]};
    el('rules').value=JSON.stringify(rules);
    assertFits('rules');
    await el('preview').onclick();
    check(!el('save').disabled && !el('review').hidden,'valid preview');
    el('next').click();
    assertFits('preview');
    await el('save').onclick();
    check(normalized((await ext.storage.local.get('rules')).rules)===normalized(rules),'save');
    el('rules').value='{';
    await el('preview').onclick();
    check(el('save').disabled && !el('edit').hidden,'invalid import');
    el('modelTab').click();
    const evidence=zone=>({generation:1,ageSec:2,path:'matched',zone});
    const test={generation:1,exits:{A:evidence('America/New_York'),B:evidence('America/Chicago')}};
    el('snapshot').value=JSON.stringify(test);
    assertFits('model');
    const ids=[];
    for(const r of rules.rules) ids.push(await openTab(r.domain));
    for(const [i,r] of rules.rules.entries()){
        await ext.tabs.update(ids[i],{active:true});
        await delay(140);
        await el('simulate').onclick();
        if(!WITHGRANT){
            check(el('clock').textContent==='—'&&!el('expected').textContent,'permission denied');
            continue;
        }
        check(el('match').textContent===r.domain+' → '+r.route,'match '+r.route);
        check(el('clock').textContent.includes(Intl.DateTimeFormat().resolvedOptions().timeZone),'clock');
        if(i<2)check(el('expected').textContent.includes(test.exits[r.route].zone),'simulated zone');
        assertFits(r.route);
    }
    if(WITHGRANT){
        await ext.tabs.update(ids[0],{active:true});
        await delay(120);
        test.exits.A.zone='America/Los_Angeles';
        el('snapshot').value=JSON.stringify(test);
        await el('inspect').onclick();
        check(el('expected').textContent.includes('America/Los_Angeles'),'change');
        test.exits.A.ageSec=300;
        el('snapshot').value=JSON.stringify(test);
        await el('inspect').onclick();
        check(el('expected').textContent.includes('expired'),'expiry');
        await ext.tabs.update(ids[0],{url:'http://direct.localhost:PORTNUMBER/clock'});
        await delay(440);
        await el('inspect').onclick();
        check(el('match').textContent==='direct.localhost → DIRECT','to direct');
        await ext.tabs.remove(ids[1]);
        await el('inspect').onclick();
        check(el('match').textContent==='direct.localhost → DIRECT','neighbor closed');
        // Chrome may skip programmatic loads when using the browser Back button.
        // Exercise document history on our own loopback tab and wait for its commit.
        await ext.scripting.executeScript({
            target:{tabId:ids[0],frameIds:[0]},
            func:()=>{setTimeout(()=>history.back(),30)}
        });
        for(let n=0;n<50;n++){
            await delay(100);
            const t=await ext.tabs.get(ids[0]);
            if(t.status==='complete' && new URL(t.url).hostname==='a.localhost')break;
        }
        await el('inspect').onclick();
        check(el('match').textContent==='a.localhost → A','back');
    }
    check(normalized(await ext.storage.local.get(null))===normalized({rules}),'stored more than rules');
    return 'ok';
}
run().catch(e=>String(e.message||e).slice(0,120)).then(result=>ext.tabs.create({
    url:base+'result?q='+encodeURIComponent(JSON.stringify({result,metrics})),active:false
}));
