const assert=require("node:assert/strict");
require("../native/analysis.js");
function chart(keys,ln=false,count=1000) {
  const notes=Array.from({length:count},(_,i)=>{
    const t=i*90+2000;
    return Math.floor((i%keys+.5)*512/keys)+",192,"+t+(ln?",128,0,"+(t+250)+":0:0:0:0:":",1,0,0:0:0:0:");
  });
  return "osu file format v14\n[General]\nMode: 3\n[Difficulty]\nCircleSize:"+keys+
    "\nOverallDifficulty:8\n[TimingPoints]\n0,500,4,2,1,100,1,0\n[HitObjects]\n"+notes.join("\n");
}
function check(k,n,ln=false,rate=1) {
    const fields=insight(chart(k,ln),n,rate,JSON.stringify({comp:6,windowLN:ln}),true).split("\t");
    assert.ok(Number(fields[0])>0 && fields[1] && fields[3].startsWith(ln?"LN":"RC"));
    const curve=fields[5].split(",").map(Number);
    assert.ok(Number.isFinite(+fields[6]) && +fields[6]>=0);
    assert.ok(curve.length===128 && curve.every(Number.isFinite) && Math.max(...curve)>0);
    const bars=fields[3].split("\n").slice(1).map(row=>Number(row.split("|")[1]));
    assert.deepEqual(bars,[...bars].sort((a,b)=>b-a));
    if(bars.length) assert.ok(Math.max(...bars)===100 && Math.min(...bars)>=0 && bars.length<=5);
    return fields;
}
for (let name of ["Mixed","Sunny","Azusa","Roxy","Daniel","Companella","XDC1","Polaris","Proj7k"]) {
    check(name.startsWith("P")?7:4,name);
}
assert.match(check(4,"Mixed",true,1.35)[1],/LN/);
check(6,"Sunny",true);
assert.equal(check(7,"Polaris",true)[2],"Polaris");
assert.equal(check(7,"Mixed")[2],"Polaris");
assert.equal(check(7,"Proj7k")[2],"Proj7k");
assert.equal(check(4,"Mixed")[2],"Azusa+Companella");
const dense=chart(4).split("[HitObjects]")[0]+"[HitObjects]\n"+
    Array.from({length:1600},(_,i)=>((i*3+Math.floor(i/7))%4*128+64)+",192,"+(i*41+2000)+",1,0,0:0:0:0:").join("\n");
const combo=insight(dense,"Mixed",1,"{}",true).split("\t");
assert.equal(combo[2],"Roxy+XDC1");
assert.equal(combo[1],"Gamma mid/high");
assert.equal(combo[0],insight(dense,"Sunny",1,"{}",false).split("\t")[0]);
const changes=chart(4).split("[HitObjects]")[0]+"[HitObjects]\n"+
    Array.from({length:560},(_,i)=>((i%4)*128+64)+",192,"+
        (i<80?2000+i*250:22000+(i-80)*42)+",1,0,0:0:0:0:").join("\n");
const live=rate=>insight(changes,"#live",rate,"{}",false).split("\n").map(line=>line.split("\t"));
const map=live(1);
const peak=rate=>Math.max(...live(rate).map(s=>+s[2]));
assert.ok(map.length>1 && peak(2)>peak(1) && peak(1)>peak(.5));
assert.ok(Math.max(...map.filter(s=>s[0]>=22000).map(s=>+s[2]))>+map[0][2]);
console.log("PASS: rising local difficulty, rate-adjusted clock and descending pattern amounts");
console.log("PASS: 9 MMA estimators, 4/6/7K, speed, SunnyWindow, Mixed routing, relative pattern bars");

