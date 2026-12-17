import {profile,preview,migrate,explain,snapshot} from './policy.mjs';

const api=globalThis.browser??globalThis.chrome;
const el=id=>document.getElementById(id);
const ru=navigator.language.startsWith('ru');
const tr=(en,rus)=>ru?rus:en;
if(ru) {
    document.documentElement.lang='ru';
    for(const [id,text] of Object.entries({mode:'Диагностика',page:'Пояс страницы',inspectName:'Прочитать вкладку',readName:'Время',modelName:'Модель',reviewTitle:'Изменения',
        revise:'Изменить',clear:'Очистить',simulate:'Сравнить',
        settings:'Правила',label:'JSON профиля или один домен в строке',legacyLabel:'Назначить списку выход A',
        stateLabel:'Снимок JSON для моделирования (не сохраняется)',preview:'Сравнить',save:'Сохранить правила'})) el(id).textContent=text;
}
el('hint').textContent=tr('Reads only the main frame. No correction. The first read and reload requirement are unknown.',
    'Только основной документ. Коррекция выключена. Первое чтение и необходимость обновления неизвестны.');
const panels=['home','edit','model','review'];
const buttons=['readTab','rulesTab','modelTab'];
function show(panel){
    for(const id of panels)el(id).hidden=id!==panel;
    for(const [i,id] of buttons.entries())
        el(id).setAttribute('aria-pressed',String(panels[i]===(panel==='review'?'edit':panel)));
}
for(const [i,id] of buttons.entries()) el(id).onclick=()=>show(panels[i]);
el('prev').setAttribute('aria-label',tr('Previous change','Предыдущее изменение'));
el('next').setAttribute('aria-label',tr('Next change','Следующее изменение'));
el('revise').onclick=()=>show('edit');
el('simulate').onclick=()=>{show('home');return inspect()};
el('clear').onclick=()=>{
    el('snapshot').value='';
    el('expected').textContent='';
};
let diffs=[],index=0;
function page(n){
    if(!diffs.length)return;
    index=Math.max(0,Math.min(n,diffs.length-1));
    el('changes').textContent=diffs[index];
    el('position').textContent=(index+1)+' / '+diffs.length;
    el('prev').disabled=!index;
    el('next').disabled=index+1===diffs.length;
}
el('prev').onclick=()=>page(index-1);
el('next').onclick=()=>page(index+1);
const empty={version:1,routes:[],rules:[]};
const local=api.storage.local;
const stored=async()=>profile((await local.get('rules')).rules??empty);
const invalid=tr('Invalid profile or storage unavailable','Проверьте профиль и доступ к хранилищу');
let pending,original;
function reset(){
    pending=undefined;
    diffs=[];
    el('notice').textContent='';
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
        const exits=tr('Exits','Выходы');
        diffs=[];
        for(let i=0;i<Math.max(1,original.routes.length,next.routes.length);i+=2){
            const names=profile=>profile.routes.slice(i,i+2).join(', ')||'—';
            diffs.push(exits+'\n'+names(original)+' → '+names(next));
        }
        for(const c of changes){
            const direction=(c.from??'—')+' → '+(c.to??'—');
            diffs.push(c.domain+'\n'+direction);
        }
        page(0);
        show('review');
        pending=next;
        el('save').disabled=false;
    }catch{el('notice').textContent=invalid;show('edit')}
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
        show('edit');
        el('notice').textContent=tr('Saved locally','Сохранено на устройстве');
        el('match').textContent='';
        el('expected').textContent='';
    }catch{reset();show('edit');el('notice').textContent=tr('Could not save. Preview again.','Не удалось сохранить. Повторите сравнение.')}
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
        const minutes=Math.abs(result.offset);
        el('clock').textContent=result.zone+' · UTC'+(result.offset<=0?'+':'−')+
            String(Math.floor(minutes/60)).padStart(2,'0')+':'+String(minutes%60).padStart(2,'0');
        el('match').textContent=d.rule?d.rule+' → '+d.route:tr('No matching rule','Нет совпадения');
    }catch{el('match').textContent=tr('Unavailable. Open an allowed web page.','Нет доступа. Выберите разрешённую веб-страницу.')}
    finally{el('inspect').disabled=false}
}
el('snapshot').oninput=()=>{el('expected').textContent=''};
el('inspect').onclick=inspect;
try{el('rules').value=JSON.stringify(await stored(),null,2)}
catch{el('notice').textContent=invalid;show('edit')}
await inspect();
