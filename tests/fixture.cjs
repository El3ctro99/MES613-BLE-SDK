// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 El3ctro99.

const crypto=require("node:crypto"),fs=require("node:fs");
const b=(...arr)=>Buffer.from(arr),join=(...arr)=>Buffer.concat(arr);
const seq=(n,start)=>Buffer.from(Array.from({length:n},(_,i)=>i+start));
const token=seq(12,1),app=seq(16,30),dev=seq(16,60);
const mat=Buffer.from(crypto.hkdfSync("sha256",token,join(app,dev),"mible-login-info",40));
const key=tx=>mat.subarray(tx?16:0,tx?32:16);
const proof=tx=>crypto.createHmac("sha256",key(tx)).update(tx?join(app,dev):join(dev,app)).digest();
const records=[];
function seal(tx,n,data){
 const iv=Buffer.alloc(12); mat.copy(iv,0,tx?36:32,tx?40:36);iv.writeUInt32LE(n,8);
 const c=crypto.createCipheriv("aes-128-ccm",key(tx),iv,{authTagLength:4});
 const ct=join(c.update(data),c.final()),tag=c.getAuthTag();
 const open=crypto.createDecipheriv("aes-128-ccm",key(tx),iv,{authTagLength:4});
 open.setAuthTag(tag);
 const decoded=join(open.update(ct),open.final());
 if(!decoded.equals(data)) throw Error("CCM roundtrip");
 records.push({direction:tx?"app":"device",counter:n,nonce:iv,plaintext:data,ciphertext:ct,tag,decoded});
 return join(b(n,0),ct,tag)
}
let lines=[];
const wide=process.argv.includes("--wide-login");
const exp=process.argv.find(x=>x.startsWith("--experimental="))?.split("=")[1];
const write=process.argv.find(x=>x.startsWith("--write="))?.split("=")[1];
const probe=write?"write":exp?"experimental":process.argv.includes("--charge")?"charge":process.argv.includes("--unknown")?"unknown":"base";
function step(tx,id,bytes){lines.push((tx?">":"<")+id+" "+bytes.toString("hex"))}
function send(id,kind,data){
 const chunk=wide&&id===25?242:18;
 step(true,id,b(0,0,0,kind,Math.ceil(data.length/chunk),0));
 step(false,id,b(0,0,1,1));
 for(let k=0;k<data.length;k+=chunk)step(true,id,join(b(k/chunk+1,0),data.subarray(k,k+chunk)));
 step(false,id,b(0,0,1,0))
}
function recv(id,kind,data){step(false,id,join(b(0,0,2,kind),data));step(true,id,b(0,0,3,0))}
step(true,16,b(36,0,0,0));send(25,11,app);recv(25,13,dev);recv(25,12,proof(false));send(25,10,proof(true));step(false,16,b(33,0,0,0));
send(26,0,seal(true,0,b(5,32,177,0,240)));recv(27,0,seal(false,1,b(5,32,177,0,240)));
if(process.argv.includes("--dashboard") || process.argv.includes("--dashboard-write") || process.argv.includes("--dashboard-write-fail")) {
 let tx=1,rx=2,tid=178;
 const properties=[[3,1003,16,72],[4,1041,16,179],[3,1034,16,0],[7,4,0,0],[7,5,48,120],[7,6,16,85],[7,7,16,85],[7,8,16,85],[7,2,48,120]];
 const prop=(s,p)=>properties.find(x=>x[0]===s&&x[1]===p);
 function get(rows) {
  const pairs=rows.flatMap(([s,p])=>[s,p&255,p>>8]);
  send(26,0,seal(true,tx++,b(6+pairs.length,32,tid,0,2,rows.length,...pairs)));
  const vals=rows.flatMap(([s,p,t,v])=>[s,p&255,p>>8,0,0,t===48?2:1,t,v&255,...(t===48?[v>>8]:[])]);
  recv(27,0,seal(false,rx++,b(6+vals.length,32,tid++,0,3,rows.length,...vals)));
 }
 function set(row,v) {
  const [s,p,t]=row;
  send(26,0,seal(true,tx++,b(12,32,tid,0,0,1,s,p&255,p>>8,1,t,v)));
  recv(27,0,seal(false,rx++,b(11,32,tid++,0,1,1,s,p&255,p>>8,0,0)));
  row[3]=v;
 }
 if(process.argv.includes("--dashboard")) {
  get(properties.slice(0,2));for(const row of properties.slice(2))get([row]);
 } else {
  const edits=[[7,4,1],[7,6,88],[7,7,81],[7,8,81]];
  for(const [s,p,v] of edits) {
   const row=prop(s,p);get([row]);set(row,v);
   if(process.argv.includes("--dashboard-write-fail")&&p===6){row[3]=85;get([row]);break;}
   get([row]);
  }
  if(!process.argv.includes("--dashboard-write-fail")){get(properties.slice(0,2));for(const row of properties.slice(2))get([row]);}
 }
} else if(probe==="write") {
 const [s,p,old,v,actual,ackMode]=write.split("-").map(Number);
 const type=p===4?0:16;
 const snap=(tid,val)=>b(14,32,tid,0,3,1,s,p&255,p>>8,0,0,1,type,val);
 send(26,0,seal(true,1,b(9,32,178,0,2,1,s,p&255,p>>8)));
 recv(27,0,seal(false,2,snap(178,old)));
 if(old!==v && (p===4 ? old<=1 : old>=81&&old<=90)) {
   send(26,0,seal(true,2,b(12,32,179,0,0,1,s,p&255,p>>8,1,type,v)));
   // Synthetic ACK with the verified field layout.
   recv(27,0,seal(false,3,b(11,32,ackMode===1?177:179,0,1,1,s,p&255,p>>8,0,0)));
   if(ackMode!==1) {
     send(26,0,seal(true,3,b(9,32,180,0,2,1,s,p&255,p>>8)));
     recv(27,0,seal(false,4,snap(180,actual)));
   }
 }
} else if(probe==="base") {
 send(26,0,seal(true,1,b(12,32,178,0,2,2,3,235,3,4,17,4)));
 recv(27,0,seal(false,2,b(22,32,178,0,3,2,3,235,3,0,0,1,16,42,4,17,4,0,0,1,16,67)));
} else if(probe==="experimental") {
 const [s,p]=exp.split("-").map(Number);
 const type=s===7&&[1,4].includes(p)?0:s===7&&[2,5].includes(p)?48:16;
 const v=type===0?1:type===48?300:2;
 const data=type===48?[v&255,v>>8]:[v];
 send(26,0,seal(true,1,b(9,32,178,0,2,1,s,p&255,p>>8)));
 recv(27,0,seal(false,2,b(13+data.length,32,178,0,3,1,s,p&255,p>>8,0,0,data.length,type,...data)));
} else {
 const [s,p,v]=probe==="charge"?[3,1034,1]:[5,1018,179];
 send(26,0,seal(true,1,b(9,32,178,0,2,1,s,p&255,p>>8)));
 recv(27,0,seal(false,2,b(14,32,178,0,3,1,s,p&255,p>>8,0,0,1,16,v)));
}
fs.writeFileSync(process.argv.includes("--dashboard")?"research/synthetic-dashboard.txt":process.argv.includes("--dashboard-write")?"research/synthetic-dashboard-write.txt":process.argv.includes("--dashboard-write-fail")?"research/synthetic-dashboard-write-fail.txt":write?`research/synthetic-write-${write}.txt`:exp?`research/synthetic-${exp}.txt`:probe!=="base"?`research/synthetic-${probe}.txt`:wide?"research/synthetic-wide.txt":"research/synthetic.txt",lines.join("\n"))

if(process.argv.length===2) fs.writeFileSync("vectors.md",require("./report.cjs")({token,app,dev,mat,proof,records,lines}));
