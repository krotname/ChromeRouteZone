import {profile,preview,migrate,explain,snapshot} from './policy.mjs';

const api=globalThis.browser??globalThis.chrome;
const el=id=>document.getElementById(id);
const ru=navigator.language.startsWith('ru');
const tr=(en,rus)=>ru?rus:en;
if(ru) {
    document.documentElement.lang='ru';
    for(const [id,text] of Object.entries({mode:'Диагностика',page:'Пояс страницы',inspect:'Прочитать вкладку',
        settings:'Локальные правила',label:'JSON профиля или один домен в строке',legacyLabel:'Назначить списку выход A',
        stateLabel:'Снимок JSON для моделирования (не сохраняется)',preview:'Сравнить',save:'Сохранить правила'})) el(id).textContent=text;
}
el('hint').textContent=tr('Reads only the main frame. No correction. The first read and reload requirement are unknown.',
    'Только основной документ. Коррекция выключена. Первое чтение и необходимость обновления неизвестны.');
const empty={version:1,routes:[],rules:[]};
const local=api.storage.local;
const stored=async()=>profile((await local.get('rules')).rules??empty);
const invalid=tr('Invalid profile or storage unavailable','Проверьте профиль и доступ к хранилищу');
let pending,original;
function reset(){
    pending=undefined;
    el('save').disabled=true;
    el('changes').textContent='';
}
for(const id of ['legacy','rules'])el(id).oninput=reset;
el('preview').onclick=async()=>{
    reset();
    try{
        original=await stored();
        const text=el('rules').value;
        const input=el('legacy').checked?migrate(text):JSON.parse(text);
        const {next,changes}=preview(original,input);
        el('changes').textContent=[(original.routes.join(', ')||'—')+' → '+(next.routes.join(', ')||'—'),
            ...changes.map(c=>c.domain+'  '+(c.from??'—')+' → '+(c.to??'—'))].join('\n');
        pending=next;
        el('save').disabled=false;
    }catch{el('changes').textContent=invalid}
};
el('save').onclick=async()=>{
    const rules=pending;
    if(!rules)return;
    el('save').disabled=true;
    try{
        if(JSON.stringify(await stored())!==JSON.stringify(original)||rules!==pending)throw Error();
        await local.set({rules});
        reset();
        el('legacy').checked=false;
        el('rules').value=JSON.stringify(rules,null,2);
        el('changes').textContent=tr('Saved locally','Сохранено на устройстве');
        el('match').textContent='';
        el('expected').textContent='';
    }catch{reset();el('changes').textContent=tr('Could not save. Preview again.','Не удалось сохранить. Повторите сравнение.')}
};
async function inspect(){
    el('inspect').disabled=true;
    el('match').textContent='';
    el('expected').textContent='';
    el('clock').textContent='—';
    try{
        const [tab]=await api.tabs.query({active:true,currentWindow:true});
        if(tab.incognito!==false || !/^https?:\/\//i.test(tab.url))throw Error();
        const [{result}]=await api.scripting.executeScript({
            target:{tabId:tab.id,frameIds:[0]},
            func:()=>({host:location.hostname,zone:Intl.DateTimeFormat().resolvedOptions().timeZone,
                offset:new Date().getTimezoneOffset()})
        });
        const config=await stored();
        // Check the active tab after every pending read and render without another await.
        const [after]=await api.tabs.query({active:true,currentWindow:true});
        if(after.incognito!==false||after.id!==tab.id||after.url!==tab.url||result.host!==new URL(tab.url).hostname)throw Error();
        const raw=el('snapshot').value.trim();
        let data;
        if(raw) {
            try{data=snapshot(JSON.parse(raw))}
            catch{el('expected').textContent=tr('Invalid snapshot','Ошибка в снимке')}
        }
        const d=explain(config,result.host,data);
        if(!raw||data) el('expected').textContent=(data?tr('Simulation','Модель'):tr('Rules','Правила'))+
            ' · '+d.zone+' · '+d.reason;
        el('clock').textContent=result.zone+' · '+(-result.offset)+' min UTC';
        el('match').textContent=d.rule?d.rule+' → '+d.route:tr('No matching rule','Нет совпадения');
    }catch{el('match').textContent=tr('Unavailable. Open an allowed web page.','Нет доступа. Выберите разрешённую веб-страницу.')}
    finally{el('inspect').disabled=false}
}
el('snapshot').oninput=()=>{el('expected').textContent=''};
el('inspect').onclick=inspect;
try{el('rules').value=JSON.stringify(await stored(),null,2)}
catch{el('changes').textContent=invalid}
await inspect();
