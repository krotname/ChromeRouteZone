// No package manager. Build from the current OS/CPU's official Node binary.
import {stripTypeScriptTypes} from 'node:module';
import {readFileSync,writeFileSync,mkdirSync,copyFileSync,chmodSync,existsSync} from 'node:fs';
import {dirname,join} from 'node:path';
import {icons} from './icons.mjs';
import {version} from './cli.mjs';

const read=file=>readFileSync(file,'utf8');
const policy=stripTypeScriptTypes(read('portable/policy.ts'));
const dir=name=>{
    const path='build/'+name;
    mkdirSync(path,{recursive:true});
    writeFileSync(path+'/policy.mjs',policy);
    copyFileSync('LICENSE',path+'/LICENSE');
    return path;
};
for(const browser of ['chrome','firefox','safari']) {
    const dest=dir(browser);
    for(const file of ['popup.html','popup.css','popup.mjs'])
        copyFileSync('browser/'+file,dest+'/'+file);
    const manifest=JSON.parse(read('browser/manifest.json'));
    icons(dest,manifest.icons);
    if(browser==='safari') delete manifest.incognito; // Not supported by WebKit. Check tab before access.
    if(browser==='firefox') manifest.browser_specific_settings={
        gecko:{id:'splittimezone@krotname.github.io',strict_min_version:'140.0',
               data_collection_permissions:{required:['none']}}
    };
    writeFileSync(dest+'/manifest.json',JSON.stringify(manifest,null,2));
}

if(process.argv.includes('--bundle')) {
    const win=process.platform==='win32';
    const dest=dir('cli');
    const runtime=join(dest,'runtime');
    mkdirSync(runtime,{recursive:true});
    for(const name of ['config.schema','snapshot.schema','rules.example','snapshot.example','sources.example'])
        copyFileSync('portable/'+name+'.json',dest+'/'+name+'.json');
    copyFileSync('portable/README.md',dest+'/README.md');
    writeFileSync(dest+'/cli.mjs',read('portable/cli.mjs').replace('./policy.ts','./policy.mjs'));
    const binary=join(runtime,win?'node.exe':'node');
    copyFileSync(process.execPath,binary);
    chmodSync(binary,0o755);
    const license=[join(dirname(process.execPath),'LICENSE'),join(dirname(process.execPath),'../LICENSE')]
        .find(p=>existsSync(p)&&read(p).includes('Node.js'));
    let text;
    if(license) text=read(license);
    else {
        const response=await fetch('https://raw.githubusercontent.com/nodejs/node/'+process.version+'/LICENSE',
            {signal:AbortSignal.timeout(20000)});
        if(!response.ok) throw Error('Missing Node license');
        text=await response.text();
    }
    if(!text.includes('Node.js') || text.length<10000) throw Error('Invalid Node license');
    writeFileSync(runtime+'/LICENSE',text);
    if(win)writeFileSync(dest+'/splittimezone.cmd','@"%~dp0runtime\\node.exe" "%~dp0cli.mjs" %*\r\n');
    else writeFileSync(dest+'/splittimezone','#!/bin/sh\nexec "$(dirname "$0")/runtime/node" "$(dirname "$0")/cli.mjs" "$@"\n',{mode:0o755});
    writeFileSync('build/platform.json',JSON.stringify({platform:process.platform,arch:process.arch,version,node:process.version}));
}
