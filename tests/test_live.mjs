// Compare the shipped adapter with upstream parsing, unindexed slicing and full length factors.
import assert from 'node:assert/strict';
import '../native/analysis.js';
import { OsuFileParser } from '../engine/livedan/js/lib/parser/osuFileParser.js';
import { calculate } from '../engine/livedan/js/lib/rework/sunnyAlgorithm.js';
import { calculateLN } from '../engine/livedan/js/lib/rework/sunnyWindowAlgorithm.js';
import { computeSegments,estimateRange } from '../engine/livedan/js/app/segment.js';
import { resolveLnLabel } from '../engine/livedan/js/app/dan.js';
import { extractNotes,applyVibroToSegments } from '../engine/livedan/js/app/vibro.js';
import { runSunnyWindowEstimatorFromText } from '../build/mma/ManiaMapAnalyser by Leo_Black/js/estimator/sunnyWindowEstimator.js';
function chart(k,groups,sv=false) {
    let t=2000;
    const notes=[];
    for(const [count,step,type] of groups) for(let i=0;i<count;i++,t+=step){
        const column=type==='vibro'?0:notes.length%k;
        const hold=type==='ln'||(type==='mixed' && i%2===0);
        notes.push(Math.floor((column+.5)*512/k)+",192,"+t+
            (hold?",128,0,"+(t+step*2-1)+":0:0:0:0:":",1,0,0:0:0:0:"));
    }
    return "osu file format v14\n[General]\nMode: 3\n[Difficulty]\nCircleSize:"+k+
        "\nOverallDifficulty:8\n[TimingPoints]\n0,500,4,2,1,100,1,0\n"+
        (sv?"2500,-50,4,2,1,100,0,0\n4500,-100,4,2,1,100,0,0\n5500,-25,4,2,1,100,0,0\n8500,-100,4,2,1,100,0,0\n":"")+
        "[HitObjects]\n"+notes.join("\n");
}
function rows(t,rate=1,opt={}){
    return insight(t,"#live",rate,JSON.stringify(opt),false).split("\n").map(x=>x.split("\t"));
}
let count=0,qualified=false,placeholder=false;
for(const k of [4,6,7]){
    const t=chart(k,[[90,172,'rc'],[250,56,'ln'],[98,75,'mixed'],[52,190,'rc']],true);
    for(const rate of [1,1.25]){
        const p=new OsuFileParser(t);p.process();
        const rc=calculate(t,rate,null,null,{withMeta:true,withGraph:true},p);
        const ln=calculateLN(t,rate,null,null,{},p);
        const notes=extractNotes(p);
        const a={keys:k,text:t,mods:{rate,odFlag:null,cvtFlag:null},start:notes[0].t,
            end:notes.at(-1).t,graph:rc.graph,rcFactor:rc.totalNotes/(rc.totalNotes+60),
            lnFactor:ln.totalNotes/(ln.totalNotes+60)};
        const ref=computeSegments(a);
        applyVibroToSegments(ref,notes);
        const actual=rows(t,rate);
        assert.equal(actual.length,ref.length);
        const full=resolveLnLabel(ln.star,k,false,true).label;
        for(let i=0;i<ref.length;i++){
            const r=ref[i],s=actual[i];
            assert.deepEqual([+s[0],+s[1],+s[2],+s[3],s[4],s[5],+s[6],+s[7]],
                [r.from,r.to,r.rc||0,r.ln||0,r.rcLabel,r.vibro?'':r.lnLabel||(full?'—':''),Number(r.vibro),r.notes]);
            if(i) assert.equal(actual[i-1][1],s[0]);
            qualified||=!!r.lnLabel;placeholder||=s[5]==='—';count++;
        }
        const fixed=rows(t,rate,{fixed:true});
        assert.equal(fixed.length,Math.ceil((a.end-a.start)/1000));
        for(let i=0;i<fixed.length;i+=7){
            const x=fixed[i],center=a.start+1000*i;
            const r=estimateRange(a,center-2000,center+1000);
            assert.deepEqual([+x[0],+x[2],+x[3]],[center,r.rc||0,r.ln||0]);
        }
    }
}
assert.ok(qualified && placeholder);
// Full LN just below its floor, with one hard LN burst.
const burst=chart(4,[[300,190,'ln'],[32,55,'ln'],[250,190,'ln']]);
assert.ok(calculateLN(burst,1,null,null,{}).star<4.832);
const burstRows=rows(burst);
assert.ok(burstRows.some(s=>s[5].includes("LN ")) && burstRows.some(s=>s[5]===""));
assert.ok(!burstRows.some(s=>s[5]==="—"));
const jack=chart(4,[[180,70,'vibro']]);
assert.ok(rows(jack).some(s=>s[6]==='1' && !s[5]));
assert.ok(rows(jack,1,{vibro:false}).every(s=>s[6]==='0'));
const plain=chart(4,[[320,90,'rc']]);
assert.ok(rows(plain).every(s=>!s[5]));
const result=(t,f)=>insight(t,"Sunny",1,JSON.stringify(f),true).split("\t");
const lnChart=chart(4,[[125,95,'mixed'],[280,55,'ln'],[190,80,'rc']],true);
const ref=runSunnyWindowEstimatorFromText(lnChart,{enableAnalyzeLN:true});
const detail=result(lnChart,{windowLN:true,composition:true});
assert.equal(+detail[6],ref.lnStar);
for(const [k,n] of ref.typePercentageData) if(k!=='All')
    assert.ok(detail[7].includes(k+" "+(100*n/595).toFixed(1)+"%"));
assert.equal(detail[9],"1");assert.equal(result(plain,{})[9],"0");
assert.equal(result(plain,{composition:true})[7],"");
assert.equal(result(plain,{meta:{Version:"VIBRO"}})[8],"1");
for(const Version of ["No Vibro","[NO-VIBRO]","no_vIBro","NoVibro","Non Vibro","Without vibro","无Vibro"]) {
    assert.equal(result(plain,{meta:{Title:"Vibro",Version}})[8],"0",Version);
    assert.equal(result(plain,{meta:{Title:Version}})[8],"0",Version);
}
assert.equal(result(plain,{meta:{Title:"No Vibro",Version:"Vibro"}})[8],"1");
for(const Version of ["SV","No SV","NoSV"]) {
    assert.equal(result(plain,{meta:{Version}})[9],"0");
    assert.equal(result(lnChart,{meta:{Version}})[9],"1");
}
const fast=chart(4,[[900,36,'rc']]);
assert.equal(result(fast,{meta:{Version:"No Vibro"},msd:[20,0,0,0,0,19]})[8],"1");
assert.equal(result(fast,{msd:[20,0,0,0,0,19]})[8],"1");
assert.equal(result(fast,{msd:[20,0,0,0,0,18.99]})[8],"0");
assert.equal(result(plain,{msd:[20,0,0,0,0,19]})[8],"0");
console.log("PASS: "+count+" LiveDan segments, 4/6/7K, 2 rates, fixed windows, LN visibility, MMA breakdown, SV and Vibro");
