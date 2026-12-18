import {timelockEncrypt,timelockDecrypt,HttpChainClient,HttpCachingChain,roundAt,roundTime,defaultChainInfo,Buffer} from 'tlock-js';
import {defaultChainOptions} from 'drand-client';
const INFO=defaultChainInfo; // drand quicknet (3 s rounds)
const VERIFY={chainHash:INFO.hash,publicKey:INFO.public_key};
const HOSTS=['https://api.drand.sh','https://api2.drand.sh','https://api3.drand.sh','https://drand.cloudflare.com'];
// encrypting needs only the network's public key: no internet
const offline={options:{...defaultChainOptions,chainVerificationParams:VERIFY},chain(){return{baseUrl:'',info:async()=>INFO}},get(){throw Error('offline')},latest(){throw Error('offline')}};
const enc=new TextEncoder(),dec=new TextDecoder();
async function lock(text,unlockMs){const round=roundAt(unlockMs,INFO);const ct=await timelockEncrypt(round,Buffer.from(enc.encode(text)),offline);return{ct,round,chain:INFO.hash}}
async function unlock(ct,clientFor){let err;for(const h of HOSTS){try{const opts={...defaultChainOptions,chainVerificationParams:VERIFY};
  const client=clientFor?clientFor(h):new HttpChainClient(new HttpCachingChain(h+'/'+INFO.hash,opts),opts);
  const b=await timelockDecrypt(ct,client);return dec.decode(b)}catch(e){err=e;if(/too early/i.test(e&&e.message))throw e}}throw err}
window.TLOCK={lock,unlock,roundAt:ms=>roundAt(ms,INFO),roundTime:r=>roundTime(INFO,r),INFO,timelockEncrypt,timelockDecrypt,Buffer};
