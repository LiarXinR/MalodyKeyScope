// Adapter for LeoBlackMT/osumania_map_analyser cd8b1813 (MIT).
// Same parser, estimators, normalization and cluster order as the desktop pipeline.
import { OsuFileParser } from "mma/parser/osuFileParser.js";
import { analyzePatternFromText } from "mma/patterns/service.js";
import { runSunnyEstimatorFromText as sunny } from "mma/estimator/sunnyEstimator.js";
import { runMixedEstimatorFromText as mixed, applyCompanellaToMixedResult as fuse } from "mma/estimator/mixedEstimator.js";
import { runAzusaEstimatorFromText as azusa } from "mma/estimator/azusaEstimator.js";
import { runRoxyEstimatorFromText as roxy } from "mma/estimator/roxyEstimator.js";
import { runDanielEstimatorFromText as daniel } from "mma/estimator/danielEstimator.js";
import { runPolarisEstimatorFromText as polaris } from "mma/estimator/polarisEstimator.js";
import { runProj7kEstimatorFromText as proj } from "mma/estimator/proj7kEstimator.js";
import { runXdc1EstimatorFromText as xdc } from "mma/estimator/xdc1Estimator.js";
import { runSunnyWindowEstimatorFromText as windowLN } from "mma/estimator/sunnyWindowEstimator.js";
import { rcLabelToNumeric } from "mma/estimator/rcDifficultyFormat.js";
import { parsePrediction, buildDisplayDifficulty, DAN_LABELS } from "mma/estimator/companellaEstimator.js";
import { live } from "./live.js";
import { PATTERNS_CONFIG } from "mma/patterns/config.js";
import { detectVibro, detectVibroFromMetadata } from "mma/patterns/chartVibro.js";

// QuickJS does not expose a browser console. Preserve LiveDan fallback paths.
if (!globalThis.console) globalThis.console={warn(){}};
const methods = {Mixed:mixed, Sunny:sunny, Azusa:azusa, Roxy:roxy, Daniel:daniel,
    XDC1:xdc, Polaris:polaris, Proj7k:proj, SunnyWindow:windowLN};

function patterns(report) {
    // Aggregate before taking the top five. The largest group sets the scale.
    const groups = new Map();
    for (const c of report.Clusters) {
        if (!groups.has(c.Pattern)) groups.set(c.Pattern,{amount:0, types:new Map()});
        const g = groups.get(c.Pattern);
        g.amount += c.Amount;
        for (const [type,fraction] of c.SpecificTypes)
            g.types.set(type,(g.types.get(type)||0)+fraction*c.Amount);
    }
    const top = Array.from(groups).sort((a,b)=>b[1].amount-a[1].amount).slice(0,5);
    const largest = Math.max(1,...top.map(([,g])=>g.amount));
    const lines = [report.ModeTag + "  ·  " + (report.Category === "Uncategorised" ? "未分类" : report.Category)];
    for (const [name,g] of top) {
        const types = Array.from(g.types).sort((a,b)=>b[1]-a[1]);
        const sub = types.length ? " · " + types[0][0] : "";
        lines.push(name + sub + "|" + (100*g.amount/largest).toFixed(1));
    }
    return lines.join("\n");
}

function patternFields(text) {
    try {
        const {report}=analyzePatternFromText(text);
        return [patterns(report),report.SVAmount>=PATTERNS_CONFIG.SV_AMOUNT_THRESHOLD ? 1 : 0];
    } catch { return ["键型未识别",0]; }
}

function taggedVibro(meta) {
    if (!meta) return false;
    // A named difficulty takes precedence over a song-wide designation.
    const negative = /(?:\b(?:no|non|not|without)|[无無非])[\s_-]*vibro/i;
    const level=meta.Version ?? meta.version ?? "";
    if (negative.test(level)) return false;
    if (detectVibroFromMetadata({Version:level})) return true;
    const title=meta.Title ?? meta.title ?? "";
    return !negative.test(title) && detectVibroFromMetadata({Title:title});
}

globalThis.insight = function(text, name, rate, featureJSON, includePatterns) {
    if (name === "#live") return live(text,rate,JSON.parse(featureJSON));
    if (name === "#patterns") return patternFields(text).join("\t");
    const parser = new OsuFileParser(text);
    parser.process();
    const opts = {speedRate:rate, withGraph:false};
    const f = JSON.parse(featureJSON);
    if (f.msd && f.seconds > 300) {
        const [Overall,Stream,Jumpstream,Handstream,Stamina,JackSpeed,Chordjack,Technical] = f.msd;
        opts.marathonCorrection = {durationS:f.seconds, ettValues:{Overall,Stream,Jumpstream,Handstream,Stamina,JackSpeed,Chordjack,Technical}};
    }
    // A previous model on this exact chart and rate already produced the curve.
    // The Java host retains its 128 display samples. Never retain raw graph arrays.
    const base = f.reuse?.base ?? sunny(text,{...opts,withGraph:!f.menu},parser);
    if (name === "#profile") {
        const [details,sv]=includePatterns?patternFields(text):["",0];
        return [displayProfile(base,parser,rate),details,sv].join("\t");
    }
    let comp = null;
    if (Number.isFinite(f.comp)) {
        // Upstream grades the unrounded prediction; only the fusion input is rounded.
        const {danIndex,variant}=parsePrediction(f.comp);
        comp={numericDifficulty:Number(f.comp.toFixed(2)),estDiff:buildDisplayDifficulty(DAN_LABELS[danIndex],variant)};
    }
    let r = base, used = name;
    if (name === "Companella") {
        if (!comp) throw Error("Companella unavailable");
        r = comp;
    } else if (name !== "Sunny") {
        if (name === "Azusa") {
            opts.forceSunnyReferenceHo = true;
            if(f.daniel) opts.precomputedDanielResult=f.daniel;
        }
        if (["Mixed","Polaris","Proj7k","SunnyWindow"].includes(name)) opts.precomputedSunnyResult = base;
        r = methods[name](text, opts, parser);
        if (name === "Mixed" && comp && r.mixedCompanellaPlan) r = fuse(r,comp);
        if (r.unsupported && name === "XDC1") {
            r = {unsupported:true,estDiff:r.estDiff.includes("below Alpha") ? "< Alpha low" : "超出估算范围"};
        } else if (r.unsupported || !Number.isFinite(r.star) || /^Invalid/.test(r.estDiff)) {
            r = base;
            used = "Sunny";
        } else {
            used = r.companellaCapsule || r.actualEstimatorAlgorithm || name;
        }
    }
    let ln=f.reuse?.ln, composition=f.reuse?.composition || "";
    if (f.windowLN && base.lnRatio > 0 && !ln) {
        const full = windowLN(text,{...opts,enableAnalyzeLN:!!f.composition,precomputedSunnyResult:base},parser);
        ln={estDiff:full.estDiff,lnStar:full.lnStar};
        if (full.typePercentageData) {
            const counts = Object.fromEntries(full.typePercentageData);
            if (counts.All>0) composition=["LN","HB","Mix","RC"].map(k=>
                k+" "+(100*counts[k]/counts.All).toFixed(1)+"%").join("   ");
        }
    }
    if (f.windowLN && f.composition && base.lnRatio===0) composition="RC 100%";
    const [details,sv]=includePatterns?patternFields(text):["",0];
    function pack(r,used,name,curve) {
        let label = r.estDiff || "";
        if (used === "XDC1" && !r.unsupported && base.lnRatio >= .15 && !label.includes("||") && base.estDiff.includes("||"))
            label += " || " + base.estDiff.split("||").pop().trim();
        let lnStar=0;
        if (f.windowLN && base.lnRatio > 0) {
            const parts = ln.estDiff.split("||");
            if (!r.unsupported && used!=="Proj7k" && (used!=="XDC1" || base.lnRatio>=.15))
                lnStar=ln.lnStar || 0;
            if (parts.length<2 || parts[1].trim().startsWith("<")) lnStar=0;
            if (parts.length > 1 && lnStar > 0)
                label = label.split("||")[0].trim() + " || " + parts.pop().trim();
        }
        if (f.windowLN && !lnStar && used!=="Proj7k") label=label.split("||")[0].trim();
        // Match runAnalysisPipeline's normalized display. Mixed stays Sunny even
        // when a sub-estimator contributes its own internal difficulty scale.
        const star = name === "Daniel" || (name === "Proj7k" && used === "Proj7k") ? r.star : base.star;
        const vibro=taggedVibro(f.meta) || ((r.star??base.star)>5 &&
            detectVibro({Overall:f.msd?.[0],JackSpeed:f.msd?.[5]},0.95));
        const numeric = Number.isFinite(r.numericDifficulty)?r.numericDifficulty:rcLabelToNumeric(label.split("||")[0].trim());
        return [star,label.replace(/\s*\|\|\s*/g," / "),used,details,
            Number.isFinite(numeric)?numeric:"NaN",curve,lnStar,composition,vibro?1:0,sv].join("\t");
    }

    const curve=f.reuse || f.menu ? "" : displayProfile(base,parser,rate);
    const output=pack(r,used,name,curve);
    if (!f.cache) return output;
    const snapshot=f.reuse?"":JSON.stringify({base:{...base,graph:null},ln,composition});
    return [output,snapshot,name==="Sunny"?"":pack(base,"Sunny","Sunny","")].join("\u001e");
};

// Project Sunny's time-domain strain envelope onto the full chart clock.
function displayProfile(base,parser,rate) {
    const profile = Array(128).fill(0);
    if (base.graph) {
        const {times,values} = base.graph;
        const data = parser.getParsedData();
        let first = Infinity, last = -Infinity;
        for (let i=0;i<data.noteStarts.length;i++) {
            first=Math.min(first,data.noteStarts[i]);
            last=Math.max(last,data.noteStarts[i],data.noteEnds[i]||0);
        }

        for (let j=0;j<times.length;j++) {
            const t=times[j]*rate;
            if (t<first-rate || t>last+rate || !Number.isFinite(values[j])) continue;
            const i=Math.min(127,Math.max(0,Math.floor((t-first)*128/Math.max(1,last-first))));
            profile[i]=Math.max(profile[i],values[j]);
        }
    }
    return profile.map(x=>x.toFixed(4)).join(",");
}
