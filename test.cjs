// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 El3ctro99.

const fs=require("node:fs"),p=require("node:path"),os=require("node:os"),{execFileSync:run}=require("node:child_process");
const root=__dirname, tmp=fs.mkdtempSync(p.join(os.tmpdir(),"mes613-"));
const file=(...a)=>p.join(root,...a);
const read=f=>fs.readFileSync(f,"utf8").replace(/\r\n/g,"\n");
const env=process.env;
const cache=p.join(env.GRADLE_USER_HOME||p.join(os.homedir(),".gradle"),"caches","modules-2","files-2.1");
const deps=["org.jetbrains.kotlin:kotlin-compiler-embeddable:2.0.21","org.jetbrains.kotlin:kotlin-stdlib:2.0.21","org.jetbrains.kotlin:kotlin-reflect:1.9.20","org.jetbrains.kotlin:kotlin-script-runtime:2.0.21","org.jetbrains.intellij.deps:trove4j:1.0.20200330","org.jetbrains:annotations:13.0","org.jetbrains.kotlinx:kotlinx-coroutines-core-jvm:1.6.4","org.bouncycastle:bcprov-jdk15to18:1.84"];
function jar(coordinate){
 const [group,name,v]=coordinate.split(":"),f=name+"-"+v+".jar";
 const path=p.join(cache,group,name,v);
 const found=fs.existsSync(path)&&fs.readdirSync(path).map(h=>p.join(path,h,f)).find(x=>fs.existsSync(x));
 if(!found)throw Error("Missing "+coordinate+" in Gradle cache. See README.");
 return found
}
const files=dir=>fs.readdirSync(file(dir)).filter(n=>n.endsWith(".kt")).map(n=>file(dir,n));
const exec=(cmd,args)=>run(cmd,args,{cwd:tmp,stdio:"inherit"});
try {
 fs.mkdirSync(p.join(tmp,"research"));
 const writes=new Set([...read(file("tests","WriteChecks.kt")).matchAll(/exercise\("([0-9-]+)"/g)].map(m=>m[1]));
 const flags=["","--wide-login","--charge","--unknown","--dashboard","--dashboard-write","--dashboard-write-fail",
 ...["2-2","7-1","7-2","7-4","7-5","7-6","7-7","7-8"].map(s=>"--experimental="+s),
 ...Array.from(writes,s=>"--write="+s)];
 for(const flag of flags)exec(process.execPath,[file("tests","fixture.cjs"),...(flag?[flag]:[])]);
 const report=read(p.join(tmp,"vectors.md"));
 if(process.argv.includes("--print"))process.stdout.write(report);
 else {
 if(report!==read(file("TEST-VECTORS.md")))throw Error("Vector mismatch");
 console.log(flags.length+" synthetic transcripts generated. Published vectors match.");
 const cp=env.MES613_CP||deps.map(jar).join(p.delimiter);
 const compile=(out,paths,extra=[])=>exec("java",["-cp",cp,"org.jetbrains.kotlin.cli.jvm.K2JVMCompiler","-no-stdlib","-no-reflect","-cp",[cp,...extra].join(p.delimiter),"-d",out,...paths]);
 const android=process.argv.includes("--android");
 const api=env.ANDROID_JAR||p.join(env.ANDROID_HOME||env.ANDROID_SDK_ROOT||"","platforms","android-35","android.jar");
 if(android&&!fs.existsSync(api))throw Error("Set ANDROID_JAR to API 35 android.jar");
 compile("checks.jar",[...files("core"),...files("tests"),...(android?files("android"):[])],android?[api]:[]);
 exec("java",["-cp",cp+p.delimiter+"checks.jar","ChecksKt"]);
 console.log(android?"Core, tests and Android adapter compiled. JVM tests PASS":"Core and tests compiled. JVM tests PASS");
 }
} finally {fs.rmSync(tmp,{recursive:true,force:true})}
