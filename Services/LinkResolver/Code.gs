// Ride-it private prototype: deploy as your own Apps Script web app.
// Set RIDEIT_TOKEN in Project Settings > Script properties (32+ random chars).
// Never put the token or real destination URLs in a public repo or execution logs.
function reply_(ok, value) {
  return ContentService.createTextOutput('RIDEIT1\n' + (ok ? 'OK' : 'ERR') + '\n' + value)
    .setMimeType(ContentService.MimeType.TEXT);
}
function short_(s) {
  return typeof s === 'string' && s.length <= 4096 && !/[\s\\\x00-\x1f\x7f]/.test(s) &&
    /^https:\/\/(?:maps\.app\.goo\.gl\/[A-Za-z0-9_-]+\/?|goo\.gl\/maps\/[A-Za-z0-9_-]+\/?)(?:\?[^#]*)?(?:#[^]*)?$/.test(s);
}
function long_(s) {
  return typeof s === 'string' && s.length <= 4096 && !/[\s\\\x00-\x1f\x7f]/.test(s) &&
    /^https:\/\/(?:www\.)?google\.(?:com|co\.in)\/maps(?:[/?#]|$)/.test(s)
    || typeof s === 'string' && s.length <= 4096 && !/[\s\\\x00-\x1f\x7f]/.test(s) &&
    /^https:\/\/maps\.google\.(?:com|co\.in)(?:[/?#]|$)/.test(s);
}
function matches_(a,b) {
  if (typeof a !== 'string' || typeof b !== 'string' || a.length !== b.length) return false;
  let x=0; for(let i=0;i<a.length;i++) x |= a.charCodeAt(i)^b.charCodeAt(i); return x===0;
}
function doGet() { return reply_(false,'POST_REQUIRED'); }
function doPost(e) {
  try {
    const expected=PropertiesService.getScriptProperties().getProperty('RIDEIT_TOKEN');
    if(!expected || !/^[A-Za-z0-9_-]{32,128}$/.test(expected) || !e || !e.parameter ||
       !matches_(expected,e.parameter.token)) return reply_(false,'UNAUTHORIZED');
    if(!short_(e.parameter.link)) return reply_(false,'INVALID_LINK');
    // Limit authenticated calls. This is a personal prototype, not a public API.
    const lock=LockService.getScriptLock();
    if(!lock.tryLock(1000))return reply_(false,'BUSY');
    try{
      const cache=CacheService.getScriptCache();
      if(cache.get('rideit_recent'))return reply_(false,'RATE_LIMIT');
      cache.put('rideit_recent','1',3);
    }finally{lock.releaseLock();}
    let url=e.parameter.link;
    for(let i=0;i<4;i++){
      const r=UrlFetchApp.fetch(url,{followRedirects:false,muteHttpExceptions:true,validateHttpsCertificates:true});
      const status=r.getResponseCode();
      if([301,302,303,307,308].indexOf(status)<0)return reply_(false,'NO_REDIRECT');
      const headers=r.getAllHeaders();
      const location=headers.Location||headers.location;
      if(typeof location!=='string')return reply_(false,'NO_LOCATION');
      // Only allow Google Maps; never follow arbitrary redirects, HTML or user input hosts.
      if(long_(location))return reply_(true,location);
      if(!short_(location))return reply_(false,'UNSUPPORTED_REDIRECT');
      url=location;
    }
    return reply_(false,'TOO_MANY_REDIRECTS');
  }catch(e){return reply_(false,'FETCH_FAILED');}
}
