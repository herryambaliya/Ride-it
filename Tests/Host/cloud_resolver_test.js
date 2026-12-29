'use strict';
const fs=require('fs'), vm=require('vm'), assert=require('assert');
const token='a'.repeat(64), short='https://maps.app.goo.gl/Fixture', full='https://www.google.com/maps/place/Foo/data=!3d21.25!4d72.82';
let calls=0, redirect=full, state=false;
const ctx=vm.createContext({
 ContentService:{ MimeType:{TEXT:'text'}, createTextOutput:s=>({setMimeType:()=>s}) },
 PropertiesService:{getScriptProperties:()=>({getProperty:()=>token})},
 LockService:{getScriptLock:()=>({tryLock:()=>true,releaseLock:()=>{}})},
 CacheService:{getScriptCache:()=>({get:()=>state?'1':null,put:()=>{state=true;}})},
 UrlFetchApp:{fetch:(url,opts)=>{calls++; assert(url.startsWith('https://maps.app.goo.gl/'));assert.strictEqual(opts.followRedirects,false);
    return {getResponseCode:()=>302,getAllHeaders:()=>({Location:redirect})};}}
});
vm.runInContext(fs.readFileSync(process.argv[2],'utf8'),ctx);
const post=(link,key=token)=>ctx.doPost({parameter:{link,token:key}});
assert.strictEqual(ctx.doGet(),'RIDEIT1\nERR\nPOST_REQUIRED');
assert.strictEqual(post(short,'wrong'),'RIDEIT1\nERR\nUNAUTHORIZED');
assert.strictEqual(post('https://evil.example'),'RIDEIT1\nERR\nINVALID_LINK');
assert.strictEqual(post('https://maps.app.goo.gl.evil.example/abc'),'RIDEIT1\nERR\nINVALID_LINK');
assert.strictEqual(calls,0);
assert.strictEqual(post(short),'RIDEIT1\nOK\n'+full);
assert.strictEqual(post(short),'RIDEIT1\nERR\nRATE_LIMIT');
assert.strictEqual(calls,1);
state=false;redirect='https://evil.example';assert.strictEqual(post(short),'RIDEIT1\nERR\nUNSUPPORTED_REDIRECT');
state=false;redirect='https://maps.app.goo.gl/Another';assert.strictEqual(post(short),'RIDEIT1\nERR\nTOO_MANY_REDIRECTS');
state=false;redirect='https://www.google.com.evil.example/maps?q=1,2';assert.strictEqual(post(short),'RIDEIT1\nERR\nUNSUPPORTED_REDIRECT');
state=false;redirect='https://www.google.co.in/maps?q=21.25,72.82';assert.strictEqual(post(short),'RIDEIT1\nOK\n'+redirect);
console.log('PASS Apps Script mocked request, auth, rate-limit, allowlist, redirects and exact URL return.');
