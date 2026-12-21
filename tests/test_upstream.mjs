// Compare the shipped QuickJS adapter with the unmodified MMA pipeline.
// Node 22+, after placing the upstream checkout in build/mma as in engine/bundle.py.
import assert from 'node:assert/strict';
import '../native/analysis.js';
import {runAnalysisPipeline} from '../build/mma/ManiaMapAnalyser by Leo_Black/js/pipeline/runAnalysisPipeline.js';
import {applyCompanellaToMixedResult} from '../build/mma/ManiaMapAnalyser by Leo_Black/js/estimator/mixedEstimator.js';

function chart(keys,step,ln){
    const notes=Array.from({length:750},(_,i)=>{
        const t=2000+step*i, col=(i*3+Math.floor(i/7))%keys;
        return Math.floor((col+.5)*512/keys)+",192,"+t+(ln && i%2===0?",128,0,"+(t+step*2)+":0:0:0:0:":",1,0,0:0:0:0:");
    });
    return "osu file format v14\n[General]\nMode: 3\n[Difficulty]\nCircleSize:"+keys+
        "\nOverallDifficulty:8\n[TimingPoints]\n0,500,4,2,1,100,1,0\n[HitObjects]\n"+notes.join("\n");
}
const models=["Sunny","Mixed","Azusa","Roxy","Daniel","Companella","XDC1","Polaris","Proj7k"];
// test_mixed.py validates the model separately. Inject a known shifted prediction
// at the point where upstream's main thread applies its ONNX result.
const comp={numericDifficulty:6.21,estDiff:"Reform 6 mid/high"};
let total=0,different=0;
for(const [keys,step,ln] of [[4,90,false],[4,39,false],[4,80,true],[6,70,false],[7,64,false],[7,72,true]]){
    const rawText=chart(keys,step,ln);
    for(const speedRate of [1,1.25]){
        let baseline;
        for(const estimatorAlgorithm of models){
            if(!["Sunny","Mixed"].includes(estimatorAlgorithm) &&
                    keys!==(estimatorAlgorithm.startsWith("P")?7:4)) continue;
            const ref=await runAnalysisPipeline({rawText,estimatorAlgorithm,options:{speedRate}});
            const result=ref.rework;
            const [star,label]=insight(rawText,estimatorAlgorithm,speedRate,
                JSON.stringify(keys===4?{comp:6.21}:{}),false).split("\t");
            const context=[keys,step,ln,speedRate,estimatorAlgorithm].join("/");
            assert.ok(Math.abs(Number(star)-result.star)<1e-8,context+" star "+star+" vs "+result.star);
            let rank=result.estDiff;
            if(estimatorAlgorithm==="Companella") rank=comp.estDiff;
            if(estimatorAlgorithm==="Mixed") rank=applyCompanellaToMixedResult(result,comp).estDiff;
            if(result.unsupported && estimatorAlgorithm==="XDC1")
                rank=rank.includes("below Alpha")?"< Alpha low":"超出估算范围";
            assert.equal(label,rank.replace(/\s*\|\|\s*/g," / "),context);
            if(estimatorAlgorithm==="Sunny") baseline={star,label};
            else if(star===baseline.star && label!==baseline.label) different++;
            total++;
        }
    }
}
assert.ok(different>0);
for(const [comp,expected] of [[6.099,"Reform 6 mid"],[6.101,"Reform 6 mid/high"],[20,"Kappa high"]]){
    assert.equal(insight(chart(4,90,false),"Companella",1,JSON.stringify({comp}),false).split("\t")[1],expected);
}
console.log("PASS:",total,"MMA star and rank comparisons;",different,"same stars with different ranks; Companella boundaries");
