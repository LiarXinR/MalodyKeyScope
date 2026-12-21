// Android adapter to ManiaLiveDan (MIT). No browser, socket or timer in the VM.
import { OsuFileParser } from "./livedan/js/lib/parser/osuFileParser.js";
import { calculate } from "./livedan/js/lib/rework/sunnyAlgorithm.js";
import { calculateLN } from "./livedan/js/lib/rework/sunnyWindowAlgorithm.js";
import { APP } from "./livedan/js/app/config.js";
import { formatRc,resolveLnLabel } from "./livedan/js/app/dan.js";
import { computeSegments,estimateRange } from "./livedan/js/app/segment.js";
import { extractNotes, applyVibroToSegments } from "./livedan/js/app/vibro.js";

// The host emits ordered notes with HitObjects last. Skip disjoint rows before
// slicing so each short window does not reparse tens of thousands of notes.
// Prefix maximum ends preserve crossing holds even behind many shorter notes.
function indexRows(text) {
    const pos=text.indexOf("[HitObjects]");
    if(pos<0) return;
    const head=text.slice(0,pos)+"[HitObjects]\n";
    const rows=[],starts=[],ends=[];
    let end=-Infinity;
    for (const line of text.slice(pos+12).split(/\r?\n/)) {
        if(!line.trim()) continue;
        const fields=line.split(",");
        const t=Number(fields[2]);
        if(!Number.isFinite(t) || t<starts[starts.length-1]) return;
        end=Math.max(end,t,Number(fields[3])&128?parseInt(fields[5],10):t);
        starts.push(t);ends.push(end);rows.push(line);
    }
    function bound(data,t,equal) {
        let lo=0,hi=data.length;
        while(lo<hi) {
            const i=(lo+hi)>>>1;
            if(data[i]<t || (equal && data[i]===t)) lo=i+1; else hi=i;
        }
        return lo;
    }
    return (a,b)=>head+rows.slice(bound(ends,a,false),bound(starts,b,true)).join("\n");
}

// Same centres and factors as engine.computeSectionAt. The interval stored
// for a result is its display interval, not its overlapping sampling window.
function fixedWindows(a) {
    const out=[];
    for (let from=a.start;from<a.end;from+=APP.stepMs) {
        const to=Math.min(from+APP.stepMs,a.end);
        const sampleEnd=from+APP.futureMs;
        const s=estimateRange(a,sampleEnd-APP.windowMs,sampleEnd);
        const rcLabel=s.rc>0?formatRc(s.rc,a.keys,APP.extendedRange):"";
        const lnLabel=resolveLnLabel(s.ln,a.keys,APP.extendedRange,s.ln>0).label;
        out.push({...s,from,to,rcLabel,lnLabel});
    }
    return out;
}

export function live(text,rate,options) {
    const parser = new OsuFileParser(text);
    parser.process();
    const rc = calculate(text,rate,null,null,{withMeta:true,withGraph:true},parser);
    if (!rc?.graph) throw Error("No RC graph");
    const ln = calculateLN(text,rate,null,null,{},parser);
    const data = parser.getParsedData();
    const notes = extractNotes(parser);
    const start = notes[0].t;
    let end = notes[notes.length-1].t;
    for (const t of data.noteEnds) if (t > end) end = t;
    if (end<=start) throw Error("Empty duration");
    const rcFactor=rc.totalNotes>0?rc.totalNotes/(rc.totalNotes+60):1;
    const lnFactor=ln?.totalNotes>0?ln.totalNotes/(ln.totalNotes+60):rcFactor;
    const analysis={text,sliceInput:indexRows(text),mods:{rate,odFlag:null,cvtFlag:null},
        keys:rc.columnCount,start,end,rcFactor,lnFactor,graph:rc.graph};
    const segments=options.fixed?fixedWindows(analysis):computeSegments(analysis);
    if (options.vibro!==false) applyVibroToSegments(segments,notes);
    // ManiaLiveDan ui.shouldShowLnBlock: a strong local LN can stand alone.
    // A qualified whole map reserves a dash on weaker sections. Vibro wins.
    const whole=resolveLnLabel(ln?.star,rc.columnCount,APP.extendedRange,ln?.star>0).label;
    return segments.map(s=>{
        const lnLabel=s.vibro?"":s.lnLabel || (whole?"—":"");
        return [s.from,s.to,s.rc||0,s.ln||0,s.rcLabel,lnLabel,
            s.vibro?1:0,s.notes].join("\t");
    }).join("\n");
}
