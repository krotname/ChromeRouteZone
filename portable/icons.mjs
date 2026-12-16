// Rasterize the same clock, hands and marker as res/drawable/icon.xml.
import {deflateSync,crc32} from 'node:zlib';
import {writeFileSync} from 'node:fs';

const word=n=>{const b=Buffer.alloc(4);b.writeUInt32BE(n);return b};
function chunk(name,data) {
    const payload=Buffer.concat([Buffer.from(name),data]);
    return Buffer.concat([word(data.length),payload,word(crc32(payload))]);
}
function color(x,y) {
    if ((x-78)**2+(y-21)**2<=64) return [255,207,122];
    const t=Math.max(0,Math.min(1,(14*(x-54)+8*(y-54))/260));
    if ((x-54)**2+(y-Math.max(38,Math.min(y,54)))**2<=9 ||
        (x-54-14*t)**2+(y-54-8*t)**2<=9) return [255,255,255];
    const r=(x-54)**2+(y-54)**2;
    return r>=676 && r<=1089 ? [84,228,193] : [18,60,66];
}
function png(n) {
    const buf=Buffer.alloc(n*(1+3*n));
    const samples=n<128?4:2;
    for(let j=0;j<n;j++) for(let i=0;i<n;i++) {
        const sum=[0,0,0];
        for(let a=0;a<samples;a++) for(let b=0;b<samples;b++) {
            const rgb=color(108*(i+(a+.5)/samples)/n,108*(j+(b+.5)/samples)/n);
            for(let k=0;k<3;k++) sum[k]+=rgb[k];
        }
        for(let k=0;k<3;k++) buf[j*(1+3*n)+1+3*i+k]=Math.round(sum[k]/samples**2);
    }
    return Buffer.concat([Buffer.from('89504e470d0a1a0a','hex'),
        chunk('IHDR',Buffer.concat([word(n),word(n),Buffer.from([8,2,0,0,0])])),
        chunk('IDAT',deflateSync(buf)),chunk('IEND',Buffer.alloc(0))]);
}
export function icons(dest,sizes) {
    for(const [n,name] of Object.entries(sizes)) writeFileSync(dest+'/'+name,png(Number(n)));
}
