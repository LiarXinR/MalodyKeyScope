(() => {
  // build/mma/ManiaMapAnalyser by Leo_Black/js/parser/noteColumn.js
  function xToColumn(x, keys) {
    let col = Math.trunc(x / 512 * keys);
    if (col < 0) col = 0;
    if (col > keys - 1) col = keys - 1;
    return col;
  }

  // build/mma/ManiaMapAnalyser by Leo_Black/js/parser/osuFileParser.js
  function stringToInt(value) {
    return Math.trunc(Number.parseFloat(value));
  }
  function bisectRight(arr, target) {
    let lo = 0;
    let hi = arr.length;
    while (lo < hi) {
      const mid = lo + hi >> 1;
      if (arr[mid] <= target) {
        lo = mid + 1;
      } else {
        hi = mid;
      }
    }
    return lo;
  }
  var OsuFileParser = class {
    constructor(osuText) {
      this.osuText = osuText;
      this.od = -1;
      this.columnCount = -1;
      this.specialStyle = 0;
      this.columns = [];
      this.noteStarts = [];
      this.noteEnds = [];
      this.noteTypes = [];
      this.gameMode = null;
      this.status = "init";
      this.lnRatio = 0;
      this.noteTimes = {};
      this.metaData = {};
      this.breaks = [];
      this.objectIntervals = [];
      this.timingPoints = [];
      this._tpTimes = null;
    }
    getParsedData() {
      return {
        columnCount: this.columnCount,
        specialStyle: this.specialStyle,
        columns: this.columns,
        noteStarts: this.noteStarts,
        noteEnds: this.noteEnds,
        noteTypes: this.noteTypes,
        od: this.od,
        gameMode: this.gameMode,
        status: this.status,
        lnRatio: this.lnRatio,
        metaData: this.metaData,
        breaks: this.breaks,
        objectIntervals: this.objectIntervals
      };
    }
    process() {
      const lines = this.osuText.split(/\r?\n/);
      let inMetadataSection = false;
      let inEventsSection = false;
      let inTimingSection = false;
      for (let i = 0; i < lines.length; i += 1) {
        const line = lines[i].trim();
        if (!line) {
          continue;
        }
        if (line === "[Metadata]") {
          inMetadataSection = true;
          inEventsSection = false;
          inTimingSection = false;
          continue;
        }
        if (line === "[Events]") {
          inMetadataSection = false;
          inEventsSection = true;
          inTimingSection = false;
          continue;
        }
        if (line === "[TimingPoints]") {
          inMetadataSection = false;
          inEventsSection = false;
          inTimingSection = true;
          continue;
        }
        if (line.startsWith("[") && line.endsWith("]")) {
          inMetadataSection = false;
          inEventsSection = false;
          inTimingSection = false;
        }
        if (inMetadataSection && line.includes(":")) {
          const splitIdx = line.indexOf(":");
          const key = line.slice(0, splitIdx).trim();
          const value = line.slice(splitIdx + 1).trim();
          this.metaData[key] = value;
        }
        if (inEventsSection) {
          this.parseEventLine(line);
        }
        if (inTimingSection) {
          this.parseTimingPointLine(line);
        }
        if (line.includes("OverallDifficulty:")) {
          const odPart = line.split(":")[1];
          if (odPart != null) {
            const parsed = Number.parseFloat(odPart.trim());
            if (!Number.isNaN(parsed)) this.od = parsed;
          }
        }
        if (line.includes("CircleSize:")) {
          const csPart = line.split(":")[1];
          if (csPart != null) {
            const cs = csPart.trim();
            this.columnCount = cs === "0" ? 10 : stringToInt(cs);
          }
        }
        if (line.includes("SpecialStyle:")) {
          const stylePart = line.split(":")[1];
          if (stylePart != null) {
            const style = Number.parseInt(stylePart.trim(), 10);
            if (Number.isInteger(style) && style >= 0 && style <= 2) {
              this.specialStyle = style;
            }
          }
        }
        if (line.includes("Mode:")) {
          const modePart = line.split(":")[1];
          if (modePart != null) {
            const mode = modePart.trim();
            this.gameMode = mode;
            if (mode !== "3") {
              this.status = "NotMania";
            }
          }
        }
        if (line === "[HitObjects]") {
          for (let j = i + 1; j < lines.length; j += 1) {
            const objLine = lines[j].trim();
            if (!objLine) continue;
            this.parseHitObject(objLine);
          }
          break;
        }
      }
      this.lnRatio = this.getLNRatio();
      this.noteTimes = this.getNoteTimes();
      this.objectIntervals = this.getObjectIntervals();
      if (!this.timingPoints.length) {
        this.timingPoints = [[0, 500]];
      }
      this.timingPoints.sort((a, b) => a[0] - b[0]);
      this._tpTimes = this.timingPoints.map((tp) => tp[0]);
      if (this.status !== "Fail" && this.status !== "NotMania") {
        this.status = "OK";
      }
    }
    parseEventLine(eventLine) {
      if (!eventLine || eventLine.startsWith("//")) return;
      const params = eventLine.split(",").map((part) => part.trim());
      if (params.length < 3) return;
      if (params[0] !== "2" && params[0] !== "Break") return;
      const breakStart = Number.parseInt(params[1], 10);
      const breakEnd = Number.parseInt(params[2], 10);
      if (Number.isNaN(breakStart) || Number.isNaN(breakEnd)) return;
      if (breakEnd > breakStart) {
        this.breaks.push([breakStart, breakEnd]);
      }
    }
    parseHitObject(objectLine) {
      const params = objectLine.split(",");
      if (params.length < 5) return;
      try {
        const x = stringToInt(params[0]);
        let column = 0;
        if (this.columnCount > 0) {
          column = xToColumn(x, this.columnCount);
        }
        this.columns.push(column);
        const noteStart = Number.parseInt(params[2], 10);
        const noteType = Number.parseInt(params[3], 10);
        this.noteStarts.push(noteStart);
        this.noteTypes.push(noteType);
        let noteEnd = noteStart;
        if ((noteType & 128) !== 0 && params.length >= 6) {
          const lastParamChunk = params[5].split(":");
          noteEnd = Number.parseInt(lastParamChunk[0], 10);
        }
        this.noteEnds.push(noteEnd);
      } catch {
        this.status = "Fail";
      }
    }
    parseTimingPointLine(timingLine) {
      if (!timingLine || timingLine.startsWith("//")) return;
      const parts = timingLine.split(",").map((item) => item.trim());
      if (parts.length < 2) return;
      const t = Math.trunc(Number.parseFloat(parts[0]));
      const beatLength = Number.parseFloat(parts[1]);
      const uninherited = parts.length > 6 && parts[6] ? Number.parseInt(parts[6], 10) : 1;
      if (!Number.isNaN(t) && !Number.isNaN(beatLength) && uninherited === 1 && beatLength > 0) {
        this.timingPoints.push([t, beatLength]);
      }
    }
    getBeatLengthAt(timeMs) {
      if (!this.timingPoints.length) return 500;
      const times = this._tpTimes || (this._tpTimes = this.timingPoints.map((tp) => tp[0]));
      const idx = bisectRight(times, Math.trunc(timeMs)) - 1;
      if (idx < 0) return this.timingPoints[0][1];
      return this.timingPoints[idx][1];
    }
    getLNRatio() {
      const totalNotes = this.noteTypes.length;
      if (!totalNotes) return 0;
      let lnCount = 0;
      for (const t of this.noteTypes) {
        if ((t & 128) !== 0) lnCount += 1;
      }
      return lnCount / totalNotes;
    }
    getColumnCount() {
      return this.columnCount;
    }
    getNoteTimes() {
      const noteTimes = {};
      for (let i = 0; i < this.columns.length; i += 1) {
        const col = this.columns[i];
        const time = this.noteStarts[i];
        if (!noteTimes[col]) noteTimes[col] = [];
        noteTimes[col].push(time);
      }
      for (const key of Object.keys(noteTimes)) {
        noteTimes[key].sort((a, b) => a - b);
      }
      return noteTimes;
    }
    getObjectIntervals() {
      if (!this.noteStarts.length) return [];
      const sortedStarts = [...this.noteStarts].sort((a, b) => a - b);
      const intervals = [];
      let prevStart = null;
      for (const startTime of sortedStarts) {
        const interval = prevStart == null ? 0 : startTime - prevStart;
        intervals.push([startTime, interval]);
        prevStart = startTime;
      }
      intervals.sort((a, b) => {
        if (b[1] !== a[1]) return b[1] - a[1];
        return a[0] - b[0];
      });
      return intervals;
    }
    modIN() {
      const startsByCol = {};
      for (let i = 0; i < this.columns.length; i += 1) {
        const col = this.columns[i];
        const start = this.noteStarts[i];
        if (!startsByCol[col]) startsByCol[col] = [];
        startsByCol[col].push(Number(start));
      }
      const newObjects = [];
      for (const colText of Object.keys(startsByCol)) {
        const col = Number.parseInt(colText, 10);
        const locations = startsByCol[col];
        locations.sort((a, b) => a - b);
        for (let i = 0; i < locations.length - 1; i += 1) {
          const startTime = locations[i];
          const nextTime = locations[i + 1];
          let duration = nextTime - startTime;
          const beatLength = this.getBeatLengthAt(nextTime);
          duration = Math.max(duration / 2, duration - beatLength / 4);
          const endTime = startTime + duration;
          newObjects.push([
            Math.round(startTime),
            col,
            Math.round(endTime)
          ]);
        }
      }
      newObjects.sort((a, b) => {
        if (a[0] !== b[0]) return a[0] - b[0];
        return a[1] - b[1];
      });
      this.columns = newObjects.map((obj) => obj[1]);
      this.noteStarts = newObjects.map((obj) => obj[0]);
      this.noteTypes = newObjects.map(() => 128);
      this.noteEnds = newObjects.map((obj) => obj[2]);
      this.breaks = [];
      this.lnRatio = this.getLNRatio();
      this.noteTimes = this.getNoteTimes();
      this.objectIntervals = this.getObjectIntervals();
    }
    modHO() {
      for (let i = 0; i < this.noteTypes.length; i += 1) {
        if ((this.noteTypes[i] & 128) !== 0) {
          this.noteTypes[i] = 1;
          this.noteEnds[i] = 0;
        }
      }
      this.lnRatio = this.getLNRatio();
      this.noteTimes = this.getNoteTimes();
      this.objectIntervals = this.getObjectIntervals();
    }
  };

  // build/mma/ManiaMapAnalyser by Leo_Black/js/patterns/chart.js
  var NoteType = Object.freeze({
    NOTHING: 0,
    NORMAL: 1,
    HOLDHEAD: 2,
    HOLDBODY: 3,
    HOLDTAIL: 4
  });
  function createTimeItem(time, data) {
    return { Time: Number(time), Data: data };
  }
  function createBPM(meter, msPerBeat) {
    return { Meter: meter, MsPerBeat: msPerBeat };
  }
  function createChart(keys, notes, bpm, sv) {
    return {
      Keys: keys,
      Notes: notes,
      BPM: bpm,
      SV: sv,
      get FirstNote() {
        return this.Notes[0].Time;
      },
      get LastNote() {
        return this.Notes[this.Notes.length - 1].Time;
      }
    };
  }

  // build/mma/ManiaMapAnalyser by Leo_Black/js/parser/patternOsuParser.js
  function parseSections(lines) {
    let sec = null;
    const out = {};
    for (const raw of lines) {
      const line = raw.trim();
      if (!line || line.startsWith("//")) continue;
      if (line.startsWith("[") && line.endsWith("]")) {
        sec = line.slice(1, -1);
        if (!out[sec]) out[sec] = [];
      } else if (sec != null) {
        out[sec].push(line);
      }
    }
    return out;
  }
  function parseKV(sectionLines) {
    const out = {};
    for (const line of sectionLines) {
      const idx = line.indexOf(":");
      if (idx < 0) continue;
      out[line.slice(0, idx).trim()] = line.slice(idx + 1).trim();
    }
    return out;
  }
  function findEarliestUpcomingRelease(holdingUntil) {
    let earliest = Infinity;
    for (const h of holdingUntil) {
      if (h != null && h < earliest) earliest = h;
    }
    return earliest;
  }
  function convertHitObjects(objects, keys) {
    const output = [];
    const holdingUntil = Array.from({ length: keys }, () => null);
    let lastRow = createTimeItem(-Infinity, []);
    function finishHolds(time) {
      let earliest = findEarliestUpcomingRelease(holdingUntil);
      while (earliest < time) {
        for (let k = 0; k < keys; k += 1) {
          if (holdingUntil[k] === earliest) {
            if (earliest > lastRow.Time) {
              lastRow = createTimeItem(earliest, Array.from({ length: keys }, () => NoteType.NOTHING));
              output.push(lastRow);
              for (let kk = 0; kk < keys; kk += 1) {
                if (holdingUntil[kk] != null) {
                  lastRow.Data[kk] = NoteType.HOLDBODY;
                }
              }
            }
            const cur = lastRow.Data[k];
            if (cur === NoteType.NOTHING || cur === NoteType.HOLDBODY) {
              lastRow.Data[k] = NoteType.HOLDTAIL;
              holdingUntil[k] = null;
            } else {
              throw new Error("impossible (HOLDTAIL overwrite conflict)");
            }
          }
        }
        earliest = findEarliestUpcomingRelease(holdingUntil);
      }
    }
    function addNote(column, time) {
      finishHolds(time);
      if (time > lastRow.Time) {
        lastRow = createTimeItem(time, Array.from({ length: keys }, () => NoteType.NOTHING));
        output.push(lastRow);
        for (let k = 0; k < keys; k += 1) {
          if (holdingUntil[k] != null) lastRow.Data[k] = NoteType.HOLDBODY;
        }
      }
      const cur = lastRow.Data[column];
      if (cur === NoteType.NOTHING) {
        lastRow.Data[column] = NoteType.NORMAL;
      } else if (cur === NoteType.NORMAL || cur === NoteType.HOLDHEAD) {
      } else {
        throw new Error(`Stacked note at ${time}, column ${column + 1}, coincides with ${cur}`);
      }
    }
    function startHold(column, time, endTime) {
      finishHolds(time);
      if (time > lastRow.Time) {
        lastRow = createTimeItem(time, Array.from({ length: keys }, () => NoteType.NOTHING));
        output.push(lastRow);
        for (let k = 0; k < keys; k += 1) {
          if (holdingUntil[k] != null) lastRow.Data[k] = NoteType.HOLDBODY;
        }
      }
      const cur = lastRow.Data[column];
      if (cur === NoteType.NOTHING || cur === NoteType.NORMAL) {
        lastRow.Data[column] = NoteType.HOLDHEAD;
        holdingUntil[column] = endTime;
      } else {
        throw new Error(`Stacked LN at ${time}, column ${column + 1}, head coincides with ${cur}`);
      }
    }
    for (const obj of objects) {
      if (obj.kind === "HitCircle") {
        addNote(xToColumn(obj.X, keys), Number(obj.Time));
      } else if (obj.kind === "Hold") {
        if (obj.EndTime > obj.Time) {
          startHold(xToColumn(obj.X, keys), Number(obj.Time), Number(obj.EndTime));
        } else {
          addNote(xToColumn(obj.X, keys), Number(obj.Time));
        }
      }
    }
    finishHolds(Infinity);
    return output;
  }
  function findBpmDurations(points, endTime) {
    const uninherited = points.filter((p) => p.kind === "Uninherited");
    if (!uninherited.length) {
      throw new Error("Beatmap has no BPM points set");
    }
    const data = /* @__PURE__ */ new Map();
    let current = Number(uninherited[0].MsPerBeat);
    let time = Number(uninherited[0].Time);
    for (const b of uninherited.slice(1)) {
      if (!data.has(current)) data.set(current, 0);
      data.set(current, data.get(current) + (Number(b.Time) - time));
      time = Number(b.Time);
      current = Number(b.MsPerBeat);
    }
    if (!data.has(current)) data.set(current, 0);
    data.set(current, data.get(current) + Math.max(endTime - time, 0));
    return data;
  }
  function convertTimingPoints(points, endTime) {
    const durations = findBpmDurations(points, endTime);
    const mostCommonMspb = [...durations.entries()].sort((a, b) => b[1] - a[1])[0][0];
    const sv = [];
    const bpm = [];
    let currentBpmMult = 1;
    for (const p of points) {
      if (p.kind === "Uninherited") {
        const mspb = Number(p.MsPerBeat);
        bpm.push(createTimeItem(Number(p.Time), createBPM(Number(p.Meter), mspb)));
        currentBpmMult = mspb !== 0 ? Number(mostCommonMspb) / mspb : 1;
        sv.push(createTimeItem(Number(p.Time), currentBpmMult));
      } else {
        sv.push(createTimeItem(Number(p.Time), currentBpmMult * Number(p.Multiplier)));
      }
    }
    return [bpm, sv];
  }
  function cleanedSv(sv) {
    if (!sv.length) return [];
    const rev = [...sv].reverse();
    const seen = /* @__PURE__ */ new Set();
    const dedupRev = [];
    for (const item of rev) {
      if (seen.has(item.Time)) continue;
      seen.add(item.Time);
      dedupRev.push(item);
    }
    const dedup = dedupRev.reverse();
    const out = [];
    let previousValue = 1;
    for (const s of dedup) {
      if (Math.abs(Number(s.Data) - previousValue) > 5e-3) {
        out.push(s);
        previousValue = Number(s.Data);
      }
    }
    return out;
  }
  function parseTimingPoints(lines) {
    const out = [];
    for (const line of lines) {
      const parts = line.split(",").map((p) => p.trim());
      if (parts.length < 2) continue;
      const t = Number.parseFloat(parts[0]);
      const beatLen = Number.parseFloat(parts[1]);
      const meter = parts.length > 2 && parts[2] ? Number.parseInt(parts[2], 10) : 4;
      const uninherited = parts.length > 6 && parts[6] ? Number.parseInt(parts[6], 10) : 1;
      if (uninherited === 1) {
        out.push({ kind: "Uninherited", Time: t, MsPerBeat: Math.max(0, beatLen), Meter: meter });
      } else if (beatLen !== 0) {
        out.push({ kind: "Inherited", Time: t, Multiplier: -100 / beatLen });
      }
    }
    return out;
  }
  function parseHitObjects(lines) {
    const out = [];
    for (const line of lines) {
      const parts = line.split(",").map((p) => p.trim());
      if (parts.length < 5) continue;
      const x = Number.parseFloat(parts[0]);
      const time = Math.trunc(Number.parseFloat(parts[2]));
      const typ = Number.parseInt(parts[3], 10);
      const isHold = (typ & 128) !== 0;
      if (isHold) {
        let endTime = time;
        if (parts.length >= 6 && parts[5]) {
          const endPart = parts[5].split(":")[0];
          const parsed = Number.parseFloat(endPart);
          if (!Number.isNaN(parsed)) endTime = Math.trunc(parsed);
        }
        out.push({ kind: "Hold", X: x, Time: time, EndTime: endTime });
      } else {
        out.push({ kind: "HitCircle", X: x, Time: time });
      }
    }
    out.sort((a, b) => a.Time - b.Time);
    return out;
  }
  function parseOsuManiaFromText(osuText) {
    const lines = osuText.split(/\r?\n/);
    const sections = parseSections(lines);
    const diff = parseKV(sections.Difficulty || []);
    let keys = 4;
    try {
      keys = Math.trunc(Number.parseFloat(diff.CircleSize || "4"));
    } catch {
      keys = 4;
    }
    const timingPoints = parseTimingPoints(sections.TimingPoints || []);
    const hitObjects = parseHitObjects(sections.HitObjects || []);
    const snaps = convertHitObjects(hitObjects, keys);
    if (!snaps.length) {
      throw new Error("Beatmap has no hitobjects after conversion");
    }
    const endTime = snaps[snaps.length - 1].Time;
    let bpm = [];
    let sv = [];
    if (timingPoints.length) {
      [bpm, sv] = convertTimingPoints(timingPoints, endTime);
      sv = cleanedSv(sv);
    } else {
      bpm = [createTimeItem(0, createBPM(4, 500))];
      sv = [createTimeItem(0, 1)];
    }
    return createChart(keys, snaps, bpm, sv);
  }

  // build/mma/ManiaMapAnalyser by Leo_Black/js/patterns/config.js
  var RC_SUBTYPE_BASE = {
    Rolls: 1 / 3,
    Trills: 1 / 3,
    Minitrills: 1 / 3,
    Handstream: 0.65,
    "Split Trill": 0.65,
    Jumptrill: 0.65,
    Jumpstream: 0.65,
    Brackets: 0.65,
    "Double Stream": 0.65,
    "Dense Chordstream": 0.65,
    "Light Chordstream": 0.65,
    "Chord Rolls": 0.65,
    Longjacks: 0.9,
    Quadstream: 0.9,
    Gluts: 0.9,
    Chordjacks: 0.9,
    Minijacks: 0.9
  };
  var LN_SUBTYPE_BASE = {
    "Column Lock": 1.5,
    Release: 0.73,
    Shield: 0.8,
    "JS Density": 1,
    "HS Density": 1,
    "DS Density": 1,
    "LCS Density": 1,
    "DCS Density": 1,
    Inverse: 1.5,
    "Jacky WC": 0.55,
    "Speedy WC": 0.8
  };
  var PATTERNS_CONFIG = {
    CORE_RATING_MULTIPLIER: {
      Stream: 1 / 3,
      Chordstream: 0.65,
      Jacks: 0.9,
      Coordination: 0.75,
      Density: 0.9,
      Wildcard: 1
    },
    SUBTYPE_RATING_MULTIPLIER_BY_MODE: {
      RC: {
        ...RC_SUBTYPE_BASE,
        ...LN_SUBTYPE_BASE
      },
      LN: {
        ...RC_SUBTYPE_BASE,
        "Column Lock": 1.5,
        Release: 1,
        Shield: 0.8,
        "JS Density": 0.9,
        "HS Density": 0.9,
        "DS Density": 0.9,
        "LCS Density": 0.9,
        "DCS Density": 0.9,
        Inverse: 1.5,
        "Jacky WC": 0.55,
        "Speedy WC": 0.8
      },
      HB: {
        ...RC_SUBTYPE_BASE,
        "Column Lock": 1.5,
        Release: 0.3,
        Shield: 0.8,
        "JS Density": 0.9,
        "HS Density": 0.9,
        "DS Density": 0.9,
        "LCS Density": 0.9,
        "DCS Density": 0.9,
        Inverse: 0,
        "Jacky WC": 0.65,
        "Speedy WC": 0.45
      },
      Mix: {
        ...RC_SUBTYPE_BASE,
        "Column Lock": 1.5,
        Release: 0.3,
        Shield: 0.8,
        "JS Density": 0.9,
        "HS Density": 0.9,
        "DS Density": 0.9,
        "LCS Density": 0.9,
        "DCS Density": 0.9,
        Inverse: 0,
        "Jacky WC": 0.45,
        "Speedy WC": 0.45
      }
    },
    RC_CORE_LN_SCALE: 0.3,
    RC_LN_CORE_SCALE: 0,
    RELEASE_WITH_DW_MULTIPLIER: 0.8,
    LN_MODE_LOW_THRESHOLD: 0.15,
    LN_MODE_HIGH_THRESHOLD: 0.9,
    HB_ROW_RATIO_THRESHOLD: 0.1,
    BPM_CLUSTER_THRESHOLD: 5,
    PATTERN_STABILITY_THRESHOLD: 5,
    IMPORTANT_CLUSTER_RATIO: 0.5,
    CATEGORY_JS_HS_SECONDARY_RATIO: 0.4,
    SV_AMOUNT_THRESHOLD: 2e3,
    SV_SPEED_EPS: 0.05,
    SV_EXTREME_BPM_MIN: 20,
    SV_EXTREME_BPM_MAX: 450,
    SV_EXTREME_BPM_RATIO: 4,
    LONGJACK_VIBRO_RATIO_THRESHOLD: 0.6,
    LONGJACK_VIBRO_MIN_BPM: 180,
    CLUSTER_SPECIFIC_NAME_MIN_RATIO: 0,
    ENABLE_MULTI_LABEL_SAME_WINDOW: true,
    COORDINATION_SPECIFIC_ORDER: ["Column Lock", "Shield", "Release"],
    DENSITY_SPECIFIC_ORDER: ["Inverse", "JS Density", "HS Density", "DS Density", "DCS Density", "LCS Density"],
    WILDCARD_SPECIFIC_ORDER: ["Speedy WC", "Jacky WC"],
    JACKY_MIN_BPM: 90,
    SHIELD_MAX_BEAT_RATIO: 0.25,
    INVERSE_GAP_TOLERANCE_MS: 5,
    INVERSE_MIN_FILLED_LANES: 3,
    RELEASE_SCAN_ROWS: 4,
    RELEASE_MIN_TAIL_ROWS: 4,
    RELEASE_ROLL_POINTS: 2,
    RELEASE_FULL_MATCH_ROWS: 5,
    JACKY_CONTEXT_WINDOW: 6,
    JACKY_FALLBACK_MAX_MSPB: 185
  };
  function modeTagFromLnRatio(lnRatio) {
    if (!Number.isFinite(lnRatio)) {
      return "Mix";
    }
    if (lnRatio <= PATTERNS_CONFIG.LN_MODE_LOW_THRESHOLD) {
      return "RC";
    }
    if (lnRatio >= PATTERNS_CONFIG.LN_MODE_HIGH_THRESHOLD) {
      return "LN";
    }
    return "Mix";
  }

  // build/mma/ManiaMapAnalyser by Leo_Black/js/patterns/primitives.js
  var Direction = {
    NONE: "None",
    LEFT: "Left",
    RIGHT: "Right",
    OUTWARDS: "Outwards",
    INWARDS: "Inwards"
  };
  function keysOnLeftHand(keymode) {
    if (keymode === 3) return 2;
    if (keymode === 4) return 2;
    if (keymode === 5) return 3;
    if (keymode === 6) return 3;
    if (keymode === 7) return 4;
    if (keymode === 8) return 4;
    if (keymode === 9) return 5;
    if (keymode === 10) return 5;
    return Math.max(1, Math.floor(keymode / 2));
  }
  function beatLengthAt(chart, time) {
    if (!chart.BPM.length) return 500;
    let current = chart.BPM[0].Data.MsPerBeat;
    for (const item of chart.BPM) {
      if (item.Time > time) break;
      current = item.Data.MsPerBeat;
    }
    return current;
  }
  function detectDirection(previousRow, currentRow) {
    const pleftmost = previousRow[0];
    const prightmost = previousRow[previousRow.length - 1];
    const cleftmost = currentRow[0];
    const crightmost = currentRow[currentRow.length - 1];
    const leftmostChange = cleftmost - pleftmost;
    const rightmostChange = crightmost - prightmost;
    let direction = Direction.NONE;
    if (leftmostChange > 0) {
      direction = rightmostChange > 0 ? Direction.RIGHT : Direction.INWARDS;
    } else if (leftmostChange < 0) {
      direction = rightmostChange < 0 ? Direction.LEFT : Direction.OUTWARDS;
    } else if (rightmostChange < 0) {
      direction = Direction.INWARDS;
    } else if (rightmostChange > 0) {
      direction = Direction.OUTWARDS;
    }
    const isRoll = pleftmost > crightmost || prightmost < cleftmost;
    return [direction, isRoll];
  }
  function calculatePrimitives(chart) {
    const firstNote = chart.Notes[0].Time;
    const firstRow = chart.Notes[0].Data;
    let previousRow = [];
    for (let k = 0; k < chart.Keys; k += 1) {
      if (firstRow[k] === NoteType.NORMAL || firstRow[k] === NoteType.HOLDHEAD) {
        previousRow.push(k);
      }
    }
    if (!previousRow.length) return [];
    let previousTime = firstNote;
    let index = 0;
    const leftHandKeys = keysOnLeftHand(chart.Keys);
    const out = [];
    for (const item of chart.Notes.slice(1)) {
      const t = item.Time;
      const row = item.Data;
      index += 1;
      const currentRow = [];
      const normalNotes = [];
      const lnHeads = [];
      const lnBodies = [];
      const lnTails = [];
      for (let k = 0; k < chart.Keys; k += 1) {
        const n = row[k];
        if (n === NoteType.NORMAL || n === NoteType.HOLDHEAD) currentRow.push(k);
        if (n === NoteType.NORMAL) normalNotes.push(k);
        if (n === NoteType.HOLDHEAD) lnHeads.push(k);
        else if (n === NoteType.HOLDBODY) lnBodies.push(k);
        else if (n === NoteType.HOLDTAIL) lnTails.push(k);
      }
      if (!currentRow.length && !lnHeads.length && !lnBodies.length && !lnTails.length) {
        continue;
      }
      let direction = Direction.NONE;
      let isRoll = false;
      let jacks = 0;
      if (currentRow.length) {
        [direction, isRoll] = detectDirection(previousRow, currentRow);
        const prevSet = new Set(previousRow);
        jacks = currentRow.filter((x) => prevSet.has(x)).length;
      }
      out.push({
        Index: index,
        Time: t - firstNote,
        MsPerBeat: (t - previousTime) * 4,
        BeatLength: beatLengthAt(chart, t),
        Notes: currentRow.length,
        Jacks: jacks,
        Direction: direction,
        Roll: isRoll,
        Keys: chart.Keys,
        LeftHandKeys: leftHandKeys,
        LNHeads: lnHeads,
        LNBodies: lnBodies,
        LNTails: lnTails,
        NormalNotes: normalNotes,
        RawNotes: currentRow
      });
      if (currentRow.length) previousRow = currentRow;
      previousTime = t;
    }
    return out;
  }
  function lnPercent(chart) {
    let notes = 0;
    let lnotes = 0;
    for (const item of chart.Notes) {
      for (const n of item.Data) {
        if (n === NoteType.NORMAL) notes += 1;
        else if (n === NoteType.HOLDHEAD) {
          notes += 1;
          lnotes += 1;
        }
      }
    }
    return notes > 0 ? lnotes / notes : 0;
  }
  function svTime(chart) {
    if (!chart.SV.length) return 0;
    let total = 0;
    let time = chart.FirstNote;
    let vel = 1;
    let nonOneIntervals = 0;
    let inNonOne = false;
    for (const sv of chart.SV) {
      const curVel = Number(sv.Data);
      const curNonOne = !Number.isFinite(curVel) || Math.abs(curVel - 1) > PATTERNS_CONFIG.SV_SPEED_EPS;
      if (!Number.isFinite(vel) || Math.abs(vel - 1) > PATTERNS_CONFIG.SV_SPEED_EPS) {
        total += sv.Time - time;
      }
      if (curNonOne && !inNonOne) {
        nonOneIntervals += 1;
        inNonOne = true;
      } else if (!curNonOne) {
        inNonOne = false;
      }
      vel = curVel;
      time = sv.Time;
    }
    if (!Number.isFinite(vel) || Math.abs(vel - 1) > PATTERNS_CONFIG.SV_SPEED_EPS) {
      total += chart.LastNote - time;
    }
    if (nonOneIntervals <= 1) {
      return 0;
    }
    let extreme = false;
    const bpms = chart.BPM || [];
    if (bpms.length >= 1) {
      let prevMsPerBeat = null;
      for (const item of bpms) {
        const msPerBeat = Number(item?.Data?.MsPerBeat);
        if (!Number.isFinite(msPerBeat) || msPerBeat <= 0) {
          extreme = true;
          break;
        }
        const bpm = 6e4 / msPerBeat;
        if (bpm <= PATTERNS_CONFIG.SV_EXTREME_BPM_MIN || bpm >= PATTERNS_CONFIG.SV_EXTREME_BPM_MAX) {
          extreme = true;
          break;
        }
        if (Number.isFinite(prevMsPerBeat) && prevMsPerBeat > 0) {
          const ratio = Math.max(prevMsPerBeat / msPerBeat, msPerBeat / prevMsPerBeat);
          if (ratio >= PATTERNS_CONFIG.SV_EXTREME_BPM_RATIO) {
            extreme = true;
            break;
          }
        }
        prevMsPerBeat = msPerBeat;
      }
    }
    if (extreme) {
      return Math.max(total, PATTERNS_CONFIG.SV_AMOUNT_THRESHOLD + 1);
    }
    return total;
  }

  // build/mma/ManiaMapAnalyser by Leo_Black/js/patterns/patternsDef.js
  var {
    COORDINATION_SPECIFIC_ORDER,
    CORE_RATING_MULTIPLIER,
    DENSITY_SPECIFIC_ORDER,
    INVERSE_GAP_TOLERANCE_MS,
    INVERSE_MIN_FILLED_LANES,
    JACKY_CONTEXT_WINDOW,
    JACKY_FALLBACK_MAX_MSPB,
    JACKY_MIN_BPM,
    RELEASE_FULL_MATCH_ROWS,
    RELEASE_MIN_TAIL_ROWS,
    RELEASE_ROLL_POINTS,
    RELEASE_SCAN_ROWS,
    RC_LN_CORE_SCALE,
    RC_CORE_LN_SCALE,
    SHIELD_MAX_BEAT_RATIO,
    SUBTYPE_RATING_MULTIPLIER_BY_MODE,
    WILDCARD_SPECIFIC_ORDER
  } = PATTERNS_CONFIG;
  var CorePattern = {
    Stream: "Stream",
    Chordstream: "Chordstream",
    Jacks: "Jacks",
    Coordination: "Coordination",
    Density: "Density",
    Wildcard: "Wildcard"
  };
  var CORE_PATTERN_LIST = Object.values(CorePattern);
  function ratingMultiplier(pattern) {
    return CORE_RATING_MULTIPLIER[pattern] ?? 1;
  }
  function resolveRatingMultiplier(pattern, specificType, modeTag = "Mix") {
    const lnCorePatterns = /* @__PURE__ */ new Set([CorePattern.Coordination, CorePattern.Density, CorePattern.Wildcard]);
    const rcCorePatterns = /* @__PURE__ */ new Set([CorePattern.Stream, CorePattern.Chordstream, CorePattern.Jacks]);
    const defaultMultiplier = ratingMultiplier(pattern);
    const subtypeMap = SUBTYPE_RATING_MULTIPLIER_BY_MODE[modeTag] || SUBTYPE_RATING_MULTIPLIER_BY_MODE.Mix || {};
    let value = specificType == null ? defaultMultiplier : subtypeMap[specificType] ?? defaultMultiplier;
    if (modeTag === "RC" && lnCorePatterns.has(pattern)) {
      const mixMap = SUBTYPE_RATING_MULTIPLIER_BY_MODE.Mix || {};
      const base = specificType == null ? defaultMultiplier : mixMap[specificType] ?? defaultMultiplier;
      value = base * RC_LN_CORE_SCALE;
    }
    if (modeTag === "LN" && rcCorePatterns.has(pattern)) {
      value *= RC_CORE_LN_SCALE;
    }
    return value;
  }
  function reorderSpecific(items, preferredOrder) {
    if (items.length <= 1 || preferredOrder.length === 0) return items;
    const orderRank = new Map(preferredOrder.map((name, idx) => [name, idx]));
    return items.map((item, index) => ({ item, index })).sort((a, b) => {
      const ar = orderRank.has(a.item[0]) ? orderRank.get(a.item[0]) : orderRank.size;
      const br = orderRank.has(b.item[0]) ? orderRank.get(b.item[0]) : orderRank.size;
      if (ar !== br) return ar - br;
      return a.index - b.index;
    }).map((x) => x.item);
  }
  function asHeadPointRow(row, previousHeadCols) {
    const headCols = row.LNHeads;
    const jacks = headCols.length ? headCols.filter((c) => previousHeadCols.includes(c)).length : 0;
    let direction = Direction.NONE;
    let roll = false;
    if (previousHeadCols.length && headCols.length) {
      [direction, roll] = detectDirection(previousHeadCols, headCols);
    }
    return {
      Index: row.Index,
      Time: row.Time,
      MsPerBeat: row.MsPerBeat,
      BeatLength: row.BeatLength,
      Notes: headCols.length,
      Jacks: jacks,
      Direction: direction,
      Roll: roll,
      Keys: row.Keys,
      LeftHandKeys: row.LeftHandKeys,
      LNHeads: row.LNHeads,
      LNBodies: row.LNBodies,
      LNTails: row.LNTails,
      NormalNotes: [],
      RawNotes: headCols
    };
  }
  function headRows(xs, n) {
    const rows = [];
    let prev = [];
    for (const row of xs.slice(0, n)) {
      const hr = asHeadPointRow(row, prev);
      rows.push(hr);
      if (hr.RawNotes.length) prev = hr.RawNotes;
    }
    return rows;
  }
  function isSameHandAdjacent(colA, colB, split) {
    if (Math.abs(colA - colB) !== 1) return false;
    return colA < split === colB < split;
  }
  function jackBpm(deltaMs) {
    if (deltaMs <= 0) return 230;
    return Math.min(15e3 / deltaMs, 230);
  }
  function isLnHeadContext(xs) {
    return xs.length > 0 && xs[0].LNHeads.length > 0;
  }
  function hasLnContext(xs, window) {
    for (const row of xs.slice(0, window)) {
      if (row.LNHeads.length || row.LNBodies.length || row.LNTails.length) return true;
    }
    return false;
  }
  function inverseReady(xs) {
    if (xs.length < 5) return false;
    const win = xs.slice(0, 5);
    if (win.some((r) => r.NormalNotes.length > 0)) return false;
    const maxBodies = Math.max(...win.map((r) => r.LNBodies.length));
    if (maxBodies < INVERSE_MIN_FILLED_LANES) return false;
    const gaps = [];
    for (let i = 0; i < win.length - 1; i += 1) {
      if (win[i].LNTails.length > 0 && win[i + 1].LNHeads.length > 0) {
        gaps.push(win[i + 1].Time - win[i].Time);
      }
    }
    if (gaps.length < 2) return false;
    return Math.max(...gaps) - Math.min(...gaps) <= INVERSE_GAP_TOLERANCE_MS;
  }
  function CORE_STREAM(xs) {
    if (xs.length < 5) return 0;
    const [a, b, c, d, e] = xs;
    if (a.Notes === 1 && a.Jacks === 0 && b.Notes === 1 && b.Jacks === 0 && c.Notes === 1 && c.Jacks === 0 && d.Notes === 1 && d.Jacks === 0 && e.Notes === 1 && e.Jacks === 0) {
      if (a.RawNotes[0] !== e.RawNotes[0]) return 5;
    }
    return 0;
  }
  function CORE_JACKS(xs) {
    if (!xs.length) return 0;
    const x0 = xs[0];
    return x0.Jacks > 1 && x0.MsPerBeat < 2e3 ? 1 : 0;
  }
  function CORE_CHORDSTREAM(xs) {
    if (xs.length < 4) return 0;
    const [a, b, c, d] = xs;
    if (a.Notes > 1 && a.Jacks === 0 && b.Jacks === 0 && c.Jacks === 0 && d.Jacks === 0) {
      if (b.Notes > 1 || c.Notes > 1 || d.Notes > 1) return 4;
    }
    return 0;
  }
  function CORE_COORDINATION(xs) {
    if (!xs.length) return 0;
    const a = xs[0];
    return a.LNHeads.length || a.LNBodies.length || a.LNTails.length ? 1 : 0;
  }
  function CORE_DENSITY(xs) {
    if (!xs.length) return 0;
    return isLnHeadContext(xs) ? 1 : 0;
  }
  function CORE_WILDCARD(xs) {
    if (!xs.length) return 0;
    return isLnHeadContext(xs) ? 1 : 0;
  }
  function JACKS_CHORDJACKS(xs) {
    if (xs.length < 2) return 0;
    const [a, b] = xs;
    if (a.Notes > 2 && b.Notes > 1 && b.Jacks >= 1 && (b.Notes < a.Notes || b.Jacks < b.Notes)) {
      return 2;
    }
    return 0;
  }
  function JACKS_MINIJACKS(xs) {
    if (xs.length < 2) return 0;
    const [a, b] = xs;
    return a.Jacks > 0 && b.Jacks === 0 ? 2 : 0;
  }
  function JACKS_LONGJACKS(xs) {
    if (xs.length < 5) return 0;
    const [a, b, c, d, e] = xs;
    if (a.Jacks > 0 && b.Jacks > 0 && c.Jacks > 0 && d.Jacks > 0 && e.Jacks > 0) {
      for (const x of a.RawNotes) {
        if (b.RawNotes.includes(x) && c.RawNotes.includes(x) && d.RawNotes.includes(x) && e.RawNotes.includes(x)) {
          return 5;
        }
      }
    }
    return 0;
  }
  function JACKS_4K_QUADSTREAM(xs) {
    if (xs.length < 4) return 0;
    const [a, , c, d] = xs;
    return a.Notes === 4 && c.Jacks === 0 && d.Jacks === 0 ? 4 : 0;
  }
  function JACKS_4K_GLUTS(xs) {
    if (xs.length < 3) return 0;
    const [a, b, c] = xs;
    if (b.Jacks === 1 && c.Jacks === 1) {
      for (const x of a.RawNotes) {
        if (b.RawNotes.includes(x) && c.RawNotes.includes(x)) return 0;
      }
      return 3;
    }
    return 0;
  }
  function CHORDSTREAM_4K_HANDSTREAM(xs) {
    if (xs.length < 4) return 0;
    const [a, b, c, d] = xs;
    return a.Notes === 3 && a.Jacks === 0 && b.Jacks === 0 && c.Jacks === 0 && d.Jacks === 0 ? 4 : 0;
  }
  function CHORDSTREAM_4K_JUMPSTREAM(xs) {
    if (xs.length < 4) return 0;
    const [a, b, c, d] = xs;
    if (a.Notes === 2 && a.Jacks === 0 && b.Notes === 1 && b.Jacks === 0 && c.Jacks === 0 && d.Jacks === 0) {
      if (c.Notes < 3 && d.Notes < 3) return 4;
    }
    return 0;
  }
  function CHORDSTREAM_4K_JUMPTRILL(xs) {
    if (xs.length < 4) return 0;
    const [a, b, c, d] = xs;
    return a.Notes === 2 && b.Notes === 2 && c.Notes === 2 && d.Notes === 2 && b.Roll && c.Roll && d.Roll ? 4 : 0;
  }
  function CHORDSTREAM_4K_SPLITTRILL(xs) {
    if (xs.length < 3) return 0;
    const [a, b, c] = xs;
    return a.Notes === 2 && b.Notes === 2 && c.Notes === 2 && b.Jacks === 0 && c.Jacks === 0 && !b.Roll && !c.Roll ? 3 : 0;
  }
  function STREAM_4K_ROLL(xs) {
    if (xs.length < 3) return 0;
    const [a, b, c] = xs;
    if (a.Notes === 1 && b.Notes === 1 && c.Notes === 1) {
      const left = a.Direction === Direction.LEFT && b.Direction === Direction.LEFT && c.Direction === Direction.LEFT;
      const right = a.Direction === Direction.RIGHT && b.Direction === Direction.RIGHT && c.Direction === Direction.RIGHT;
      if (left || right) return 3;
    }
    return 0;
  }
  function STREAM_4K_TRILL(xs) {
    if (xs.length < 4) return 0;
    const [a, b, c, d] = xs;
    if (b.Jacks === 0 && c.Jacks === 0 && d.Jacks === 0) {
      if (String(a.RawNotes) === String(c.RawNotes) && String(b.RawNotes) === String(d.RawNotes)) return 4;
    }
    return 0;
  }
  function STREAM_4K_MINITRILL(xs) {
    if (xs.length < 4) return 0;
    const [a, b, c, d] = xs;
    if (b.Jacks === 0 && c.Jacks === 0) {
      if (String(a.RawNotes) === String(c.RawNotes) && String(b.RawNotes) !== String(d.RawNotes)) return 4;
    }
    return 0;
  }
  function CHORDSTREAM_7K_DOUBLE_STREAMS(xs) {
    if (xs.length < 2) return 0;
    const [a, b] = xs;
    return a.Notes === 2 && b.Notes === 2 && b.Jacks === 0 && !b.Roll ? 2 : 0;
  }
  function CHORDSTREAM_7K_DENSE_CHORDSTREAM(xs) {
    if (xs.length < 2) return 0;
    const [a, b] = xs;
    return a.Notes > 1 && b.Notes > 1 && b.Jacks === 0 ? 2 : 0;
  }
  function CHORDSTREAM_7K_LIGHT_CHORDSTREAM(xs) {
    if (xs.length < 2) return 0;
    const [a, b] = xs;
    return a.Notes > 1 && b.Notes === 1 && b.Jacks === 0 ? 2 : 0;
  }
  function CHORDSTREAM_7K_CHORD_ROLL(xs) {
    if (xs.length < 3) return 0;
    const [a, b, c] = xs;
    if (a.Notes > 1 && b.Notes > 1 && c.Notes > 1 && b.Roll && c.Roll) {
      if (b.Direction === Direction.LEFT && c.Direction === Direction.LEFT || b.Direction === Direction.RIGHT && c.Direction === Direction.RIGHT) {
        return 3;
      }
    }
    return 0;
  }
  function CHORDSTREAM_7K_BRACKETS(xs) {
    if (xs.length < 3) return 0;
    const [a, b, c] = xs;
    if (a.Notes > 2 && b.Notes > 2 && c.Notes > 2 && !b.Roll && !c.Roll && b.Jacks === 0 && c.Jacks === 0) {
      if (a.Notes + b.Notes + c.Notes > 9) return 3;
    }
    return 0;
  }
  var CHORDSTREAM_OTHER_DOUBLE_STREAMS = CHORDSTREAM_7K_DOUBLE_STREAMS;
  var CHORDSTREAM_OTHER_DENSE_CHORDSTREAM = CHORDSTREAM_7K_DENSE_CHORDSTREAM;
  var CHORDSTREAM_OTHER_LIGHT_CHORDSTREAM = CHORDSTREAM_7K_LIGHT_CHORDSTREAM;
  var CHORDSTREAM_OTHER_CHORD_ROLL = CHORDSTREAM_7K_CHORD_ROLL;
  function COORDINATION_COLUMN_LOCK(xs) {
    if (xs.length < 3) return 0;
    const split = xs[0].LeftHandKeys;
    const lnCol = xs[0].LNHeads.length ? xs[0].LNHeads[0] : null;
    if (lnCol == null) return 0;
    const adjCols = [lnCol - 1, lnCol + 1].filter((c) => c >= 0 && c < xs[0].Keys && isSameHandAdjacent(lnCol, c, split));
    if (!adjCols.length) return 0;
    for (const adj of adjCols) {
      const hits = [];
      for (const row of xs.slice(0, 8)) {
        if (row.LNBodies.includes(lnCol) && row.NormalNotes.includes(adj)) {
          hits.push(row.Time);
        }
      }
      if (hits.length < 3) continue;
      const bpms = [];
      for (let i = 0; i < hits.length - 1; i += 1) {
        bpms.push(jackBpm(hits[i + 1] - hits[i]));
      }
      if (bpms.length && Math.max(...bpms) >= JACKY_MIN_BPM) return 3;
    }
    return 0;
  }
  function COORDINATION_SHIELD(xs) {
    if (xs.length < 2) return 0;
    const [a, b] = xs;
    const dt = b.Time - a.Time;
    const beatLimit = b.BeatLength * SHIELD_MAX_BEAT_RATIO;
    if (dt < 0 || dt > beatLimit) return 0;
    for (const col of a.NormalNotes) {
      if (b.LNHeads.includes(col)) return 2;
    }
    for (const col of a.LNTails) {
      if (b.NormalNotes.includes(col)) return 2;
    }
    return 0;
  }
  function COORDINATION_RELEASE(xs) {
    if (xs.length < RELEASE_MIN_TAIL_ROWS) return 0;
    if (COORDINATION_SHIELD(xs) !== 0) return 0;
    if (inverseReady(xs)) return 0;
    if (WILDCARD_JACK(xs) !== 0) return 0;
    const pickedRows = xs.slice(0, RELEASE_SCAN_ROWS).filter((r) => r.LNTails.length === 1);
    if (pickedRows.length < RELEASE_MIN_TAIL_ROWS) return 0;
    const useRows = Math.min(RELEASE_FULL_MATCH_ROWS, pickedRows.length);
    const tails = pickedRows.slice(0, useRows).map((r) => r.LNTails[0]);
    let prev = [tails[0]];
    const rows = [];
    for (let i = 0; i < useRows; i += 1) {
      const row = pickedRows[i];
      const cur = [tails[i]];
      const [direction, roll] = detectDirection(prev, cur);
      rows.push({
        Index: row.Index,
        Time: row.Time,
        MsPerBeat: row.MsPerBeat,
        BeatLength: row.BeatLength,
        Notes: 1,
        Jacks: cur[0] === prev[0] ? 1 : 0,
        Direction: direction,
        Roll: roll,
        Keys: row.Keys,
        LeftHandKeys: row.LeftHandKeys,
        LNHeads: row.LNHeads,
        LNBodies: row.LNBodies,
        LNTails: row.LNTails,
        NormalNotes: [],
        RawNotes: cur
      });
      prev = cur;
    }
    const effectiveRows = rows.length > 1 ? rows.slice(1) : [];
    if (effectiveRows.length < RELEASE_ROLL_POINTS) return 0;
    let matched = false;
    if (RELEASE_ROLL_POINTS >= 3) {
      matched = STREAM_4K_ROLL(effectiveRows.slice(0, RELEASE_ROLL_POINTS)) !== 0;
    } else {
      const a = effectiveRows[0].RawNotes[0];
      const b = effectiveRows[1] ? effectiveRows[1].RawNotes[0] : a;
      const dt = effectiveRows[1] ? effectiveRows[1].Time - effectiveRows[0].Time : 0;
      matched = a !== b && dt > 0;
    }
    if (matched) {
      return useRows >= RELEASE_FULL_MATCH_ROWS ? 5 : 4;
    }
    return 0;
  }
  function DENSITY_4K_JUMPSTREAM(xs) {
    if (xs.length < 4 || !isLnHeadContext(xs)) return 0;
    return CHORDSTREAM_4K_JUMPSTREAM(headRows(xs, 4)) !== 0 ? 4 : 0;
  }
  function DENSITY_4K_HANDSTREAM(xs) {
    if (xs.length < 4 || !isLnHeadContext(xs)) return 0;
    return CHORDSTREAM_4K_HANDSTREAM(headRows(xs, 4)) !== 0 ? 4 : 0;
  }
  function DENSITY_4K_INVERSE(xs) {
    return inverseReady(xs) ? 5 : 0;
  }
  function DENSITY_7K_DOUBLE_STREAMS(xs) {
    if (xs.length < 2 || !isLnHeadContext(xs)) return 0;
    return CHORDSTREAM_7K_DOUBLE_STREAMS(headRows(xs, 2)) !== 0 ? 2 : 0;
  }
  function DENSITY_7K_DENSE_CHORDSTREAM(xs) {
    if (xs.length < 2 || !isLnHeadContext(xs)) return 0;
    return CHORDSTREAM_7K_DENSE_CHORDSTREAM(headRows(xs, 2)) !== 0 ? 2 : 0;
  }
  function DENSITY_7K_LIGHT_CHORDSTREAM(xs) {
    if (xs.length < 2 || !isLnHeadContext(xs)) return 0;
    return CHORDSTREAM_7K_LIGHT_CHORDSTREAM(headRows(xs, 2)) !== 0 ? 2 : 0;
  }
  var DENSITY_7K_INVERSE = DENSITY_4K_INVERSE;
  var DENSITY_OTHER_DOUBLE_STREAMS = DENSITY_7K_DOUBLE_STREAMS;
  var DENSITY_OTHER_DENSE_CHORDSTREAM = DENSITY_7K_DENSE_CHORDSTREAM;
  var DENSITY_OTHER_LIGHT_CHORDSTREAM = DENSITY_7K_LIGHT_CHORDSTREAM;
  var DENSITY_OTHER_INVERSE = DENSITY_7K_INVERSE;
  function WILDCARD_JACK(xs) {
    if (xs.length < 2 || !hasLnContext(xs, JACKY_CONTEXT_WINDOW)) return 0;
    const rows = xs.slice(0, Math.max(4, JACKY_CONTEXT_WINDOW)).filter((r) => r.Notes > 0);
    if (rows.length < 2) return 0;
    if (JACKS_CHORDJACKS(rows) !== 0 || JACKS_MINIJACKS(rows) !== 0) return 4;
    const checkRows = rows.slice(0, Math.min(4, rows.length));
    const jackRows = checkRows.filter((r) => r.Jacks > 0).length;
    if (jackRows >= 2 && checkRows.some((r) => r.Notes >= 2)) return 3;
    const fastestMspb = Math.min(...checkRows.map((r) => r.MsPerBeat));
    if (jackRows >= 2 && fastestMspb <= JACKY_FALLBACK_MAX_MSPB) return 3;
    return 0;
  }
  function WILDCARD_SPEED(xs) {
    if (xs.length < 2 || !hasLnContext(xs, 4)) return 0;
    const rows = headRows(xs, Math.min(4, xs.length));
    if (xs[0].Keys === 4) {
      if (rows.length >= 3 && STREAM_4K_ROLL(rows.slice(0, 3)) !== 0) return 3;
      if (rows.length >= 2) {
        const sameDir = (rows[0].Direction === Direction.LEFT || rows[0].Direction === Direction.RIGHT) && rows[0].Direction === rows[1].Direction;
        if (sameDir || rows[0].MsPerBeat <= 180) return 3;
      }
    } else {
      if (rows.length >= 3 && CHORDSTREAM_7K_CHORD_ROLL(rows.slice(0, 3)) !== 0) return 3;
      if (rows.length >= 2) {
        const cond = rows[0].Notes >= 2 && rows[1].Notes >= 2 && rows[0].Direction === rows[1].Direction && (rows[0].Direction === Direction.LEFT || rows[0].Direction === Direction.RIGHT);
        if (cond || rows[0].MsPerBeat <= 170) return 3;
      }
    }
    return 0;
  }
  function makeSpecificPatterns(stream, chordstream, jack, coordination, density, wildcard) {
    return {
      Stream: stream,
      Chordstream: chordstream,
      Jack: jack,
      Coordination: coordination,
      Density: density,
      Wildcard: wildcard
    };
  }
  function SPECIFIC_4K() {
    const coordination = reorderSpecific([
      ["Column Lock", COORDINATION_COLUMN_LOCK],
      ["Release", COORDINATION_RELEASE],
      ["Shield", COORDINATION_SHIELD]
    ], COORDINATION_SPECIFIC_ORDER);
    const density = reorderSpecific([
      ["JS Density", DENSITY_4K_JUMPSTREAM],
      ["HS Density", DENSITY_4K_HANDSTREAM],
      ["Inverse", DENSITY_4K_INVERSE]
    ], DENSITY_SPECIFIC_ORDER);
    const wildcard = reorderSpecific([
      ["Jacky WC", WILDCARD_JACK],
      ["Speedy WC", WILDCARD_SPEED]
    ], WILDCARD_SPECIFIC_ORDER);
    return makeSpecificPatterns(
      [["Rolls", STREAM_4K_ROLL], ["Trills", STREAM_4K_TRILL], ["Minitrills", STREAM_4K_MINITRILL]],
      [["Handstream", CHORDSTREAM_4K_HANDSTREAM], ["Split Trill", CHORDSTREAM_4K_SPLITTRILL], ["Jumptrill", CHORDSTREAM_4K_JUMPTRILL], ["Jumpstream", CHORDSTREAM_4K_JUMPSTREAM]],
      [["Longjacks", JACKS_LONGJACKS], ["Quadstream", JACKS_4K_QUADSTREAM], ["Gluts", JACKS_4K_GLUTS], ["Chordjacks", JACKS_CHORDJACKS], ["Minijacks", JACKS_MINIJACKS]],
      coordination,
      density,
      wildcard
    );
  }
  function SPECIFIC_7K() {
    const coordination = reorderSpecific([
      ["Column Lock", COORDINATION_COLUMN_LOCK],
      ["Release", COORDINATION_RELEASE],
      ["Shield", COORDINATION_SHIELD]
    ], COORDINATION_SPECIFIC_ORDER);
    const density = reorderSpecific([
      ["DS Density", DENSITY_7K_DOUBLE_STREAMS],
      ["DCS Density", DENSITY_7K_DENSE_CHORDSTREAM],
      ["LCS Density", DENSITY_7K_LIGHT_CHORDSTREAM],
      ["Inverse", DENSITY_7K_INVERSE]
    ], DENSITY_SPECIFIC_ORDER);
    const wildcard = reorderSpecific([
      ["Jacky WC", WILDCARD_JACK],
      ["Speedy WC", WILDCARD_SPEED]
    ], WILDCARD_SPECIFIC_ORDER);
    return makeSpecificPatterns(
      [],
      [["Brackets", CHORDSTREAM_7K_BRACKETS], ["Double Stream", CHORDSTREAM_7K_DOUBLE_STREAMS], ["Dense Chordstream", CHORDSTREAM_7K_DENSE_CHORDSTREAM], ["Light Chordstream", CHORDSTREAM_7K_LIGHT_CHORDSTREAM]],
      [["Longjacks", JACKS_LONGJACKS], ["Chordjacks", JACKS_CHORDJACKS], ["Minijacks", JACKS_MINIJACKS]],
      coordination,
      density,
      wildcard
    );
  }
  function SPECIFIC_OTHER() {
    const coordination = reorderSpecific([
      ["Column Lock", COORDINATION_COLUMN_LOCK],
      ["Release", COORDINATION_RELEASE],
      ["Shield", COORDINATION_SHIELD]
    ], COORDINATION_SPECIFIC_ORDER);
    const density = reorderSpecific([
      ["DS Density", DENSITY_OTHER_DOUBLE_STREAMS],
      ["DCS Density", DENSITY_OTHER_DENSE_CHORDSTREAM],
      ["LCS Density", DENSITY_OTHER_LIGHT_CHORDSTREAM],
      ["Inverse", DENSITY_OTHER_INVERSE]
    ], DENSITY_SPECIFIC_ORDER);
    const wildcard = reorderSpecific([
      ["Jacky WC", WILDCARD_JACK],
      ["Speedy WC", WILDCARD_SPEED]
    ], WILDCARD_SPECIFIC_ORDER);
    return makeSpecificPatterns(
      [],
      [["Chord Rolls", CHORDSTREAM_OTHER_CHORD_ROLL], ["Double Stream", CHORDSTREAM_OTHER_DOUBLE_STREAMS], ["Dense Chordstream", CHORDSTREAM_OTHER_DENSE_CHORDSTREAM], ["Light Chordstream", CHORDSTREAM_OTHER_LIGHT_CHORDSTREAM]],
      [["Longjacks", JACKS_LONGJACKS], ["Chordjacks", JACKS_CHORDJACKS], ["Minijacks", JACKS_MINIJACKS]],
      coordination,
      density,
      wildcard
    );
  }

  // build/mma/ManiaMapAnalyser by Leo_Black/js/patterns/findPatterns.js
  function pickSpecificFirst(specificList, remaining) {
    for (const [name, p] of specificList) {
      const n = p(remaining);
      if (n !== 0) return [n, name];
    }
    return null;
  }
  function pickSpecificAll(specificList, remaining) {
    const matched = [];
    for (const [name, p] of specificList) {
      const n = p(remaining);
      if (n !== 0) matched.push([n, name]);
    }
    return matched;
  }
  function resolvedMspb(pattern, specificType, meanMspb) {
    if (pattern === CorePattern.Density && specificType === "Inverse") {
      return 0;
    }
    return meanMspb;
  }
  function appendFoundPattern(results, pattern, specificType, n2, remaining, lastNote) {
    const d = remaining.slice(0, n2);
    const meanMspb = d.reduce((sum, x) => sum + x.MsPerBeat, 0) / d.length;
    const mixed = !d.every((x) => Math.abs(x.MsPerBeat - meanMspb) < PATTERNS_CONFIG.PATTERN_STABILITY_THRESHOLD);
    const start = remaining[0].Time;
    let end;
    if (pattern === CorePattern.Jacks) {
      const endCandidate = n2 < remaining.length ? remaining[n2].Time : lastNote;
      end = Math.max(remaining[0].Time + remaining[0].MsPerBeat * 0.5, endCandidate);
    } else {
      end = n2 < remaining.length ? remaining[n2].Time : lastNote;
    }
    results.push({
      Pattern: pattern,
      SpecificType: specificType,
      Mixed: mixed,
      Start: start,
      End: end,
      MsPerBeat: resolvedMspb(pattern, specificType, meanMspb)
    });
  }
  function appendCoreMatches(results, pattern, coreN, specificList, remaining, lastNote) {
    if (coreN === 0) return;
    if (PATTERNS_CONFIG.ENABLE_MULTI_LABEL_SAME_WINDOW) {
      const matched = pickSpecificAll(specificList, remaining);
      if (!matched.length) {
        appendFoundPattern(results, pattern, null, coreN, remaining, lastNote);
        return;
      }
      for (const [m2, specificType2] of matched) {
        appendFoundPattern(results, pattern, specificType2, Math.max(coreN, m2), remaining, lastNote);
      }
      return;
    }
    const picked = pickSpecificFirst(specificList, remaining);
    if (picked == null) {
      appendFoundPattern(results, pattern, null, coreN, remaining, lastNote);
      return;
    }
    const [m, specificType] = picked;
    appendFoundPattern(results, pattern, specificType, Math.max(coreN, m), remaining, lastNote);
  }
  var MATCHER_WINDOW = 8;
  function matches(specificPatterns, lastNote, primitives) {
    const results = [];
    let start = 0;
    while (start < primitives.length) {
      const remaining = primitives.slice(start, start + MATCHER_WINDOW);
      appendCoreMatches(results, CorePattern.Stream, CORE_STREAM(remaining), specificPatterns.Stream, remaining, lastNote);
      appendCoreMatches(results, CorePattern.Chordstream, CORE_CHORDSTREAM(remaining), specificPatterns.Chordstream, remaining, lastNote);
      appendCoreMatches(results, CorePattern.Jacks, CORE_JACKS(remaining), specificPatterns.Jack, remaining, lastNote);
      appendCoreMatches(results, CorePattern.Coordination, CORE_COORDINATION(remaining), specificPatterns.Coordination, remaining, lastNote);
      appendCoreMatches(results, CorePattern.Density, CORE_DENSITY(remaining), specificPatterns.Density, remaining, lastNote);
      appendCoreMatches(results, CorePattern.Wildcard, CORE_WILDCARD(remaining), specificPatterns.Wildcard, remaining, lastNote);
      start += 1;
    }
    return results;
  }
  function find(chart) {
    const primitives = calculatePrimitives(chart);
    let keymodePatterns;
    if (chart.Keys === 4) keymodePatterns = SPECIFIC_4K();
    else if (chart.Keys === 7) keymodePatterns = SPECIFIC_7K();
    else keymodePatterns = SPECIFIC_OTHER();
    return matches(keymodePatterns, chart.LastNote - chart.FirstNote, primitives);
  }

  // build/mma/ManiaMapAnalyser by Leo_Black/js/patterns/clustering.js
  function patternAmount(sortedStartsEnds) {
    let totalTime = 0;
    let [currentStart, currentEnd] = sortedStartsEnds[0];
    for (const [start, end] of sortedStartsEnds) {
      if (currentEnd < end) {
        totalTime += currentEnd - currentStart;
        currentStart = start;
        currentEnd = end;
      } else {
        currentEnd = Math.max(currentEnd, end);
      }
    }
    totalTime += currentEnd - currentStart;
    return totalTime;
  }
  function createClusterBuilder(value) {
    return {
      SumMs: value,
      OriginalMsPerBeat: value,
      Count: 1,
      BPM: null,
      add(v) {
        this.Count += 1;
        this.SumMs += v;
      },
      calculate() {
        const average = this.SumMs / this.Count;
        this.BPM = average <= 0 ? 0 : Math.round(6e4 / average);
      },
      get Value() {
        return this.BPM;
      }
    };
  }
  function assignClusters(patterns2) {
    const bpmsNonMixed = [];
    const bpmsMixed = /* @__PURE__ */ new Map();
    function addToCluster(msPerBeat) {
      for (const c2 of bpmsNonMixed) {
        if (Math.abs(c2.OriginalMsPerBeat - msPerBeat) < PATTERNS_CONFIG.BPM_CLUSTER_THRESHOLD) {
          c2.add(msPerBeat);
          return c2;
        }
      }
      const c = createClusterBuilder(msPerBeat);
      bpmsNonMixed.push(c);
      return c;
    }
    function addToMixedCluster(pattern, value) {
      if (bpmsMixed.has(pattern)) {
        const c2 = bpmsMixed.get(pattern);
        c2.add(value);
        return c2;
      }
      const c = createClusterBuilder(value);
      bpmsMixed.set(pattern, c);
      return c;
    }
    const patternsWithClusters = [];
    for (const p of patterns2) {
      const c = p.Mixed ? addToMixedCluster(p.Pattern, p.MsPerBeat) : addToCluster(p.MsPerBeat);
      patternsWithClusters.push([p, c]);
    }
    for (const c of bpmsNonMixed) c.calculate();
    for (const c of bpmsMixed.values()) c.calculate();
    return patternsWithClusters;
  }
  function specificClusters(patternsWithClusters, options = {}) {
    const modeTag = options.modeTag || "Mix";
    const groups = /* @__PURE__ */ new Map();
    for (const [p, c] of patternsWithClusters) {
      const key = `${p.Pattern}@@${p.Mixed ? 1 : 0}@@${c.Value}`;
      if (!groups.has(key)) {
        groups.set(key, { pattern: p.Pattern, mixed: p.Mixed, bpm: c.Value, data: [] });
      }
      groups.get(key).data.push([p, c]);
    }
    const out = [];
    for (const group of groups.values()) {
      const startsEnds = group.data.map(([m]) => [m.Start, m.End]).sort((a, b) => a[0] - b[0]);
      const dataCount = group.data.length;
      const counter = /* @__PURE__ */ new Map();
      for (const [m] of group.data) {
        if (m.SpecificType != null) {
          counter.set(m.SpecificType, (counter.get(m.SpecificType) || 0) + 1);
        }
      }
      const specificTypes = [...counter.entries()].map(([name, count]) => [name, count / dataCount]).sort((a, b) => b[1] - a[1]);
      const dominantSpecific = specificTypes.length ? specificTypes[0][0] : null;
      const amount = startsEnds.length ? patternAmount(startsEnds) : 0;
      out.push({
        Pattern: group.pattern,
        SpecificTypes: specificTypes,
        RatingMultiplier: resolveRatingMultiplier(group.pattern, dominantSpecific, modeTag),
        BPM: group.bpm,
        Mixed: group.mixed,
        Amount: amount,
        get Importance() {
          return this.Amount * this.RatingMultiplier * Number(this.BPM);
        },
        format(rate = 1) {
          const name = this.SpecificTypes.length > 0 && this.SpecificTypes[0][1] >= PATTERNS_CONFIG.CLUSTER_SPECIFIC_NAME_MIN_RATIO ? this.SpecificTypes[0][0] : this.Pattern;
          if (this.Mixed) {
            return `~${Math.round(Number(this.BPM) * rate)}BPM Mixed ${name}`;
          }
          return `${Math.round(Number(this.BPM) * rate)}BPM ${name}`;
        }
      });
    }
    const hasDW = out.some((c) => c.Pattern === "Density" || c.Pattern === "Wildcard");
    if (hasDW && PATTERNS_CONFIG.RELEASE_WITH_DW_MULTIPLIER !== 1) {
      for (const c of out) {
        if (c.SpecificTypes.some(([name, ratio]) => name === "Release" && ratio > 0)) {
          c.RatingMultiplier *= PATTERNS_CONFIG.RELEASE_WITH_DW_MULTIPLIER;
        }
      }
    }
    return out;
  }
  function calculateClusteredPatterns(patterns2, options = {}) {
    const pwc = assignClusters(patterns2);
    return specificClusters(pwc, options);
  }

  // build/mma/ManiaMapAnalyser by Leo_Black/js/patterns/categorise.js
  function isHybridChart(primary, secondary) {
    void primary;
    void secondary;
    return false;
  }
  function categoriseChart(keys, orderedClusters, svAmount) {
    void keys;
    void svAmount;
    if (!orderedClusters.length) {
      return "Uncategorised";
    }
    const firstImportance = orderedClusters[0].Importance;
    const important = [];
    for (const cluster of orderedClusters) {
      if (cluster.Importance / firstImportance > PATTERNS_CONFIG.IMPORTANT_CLUSTER_RATIO) {
        important.push(cluster);
      } else {
        break;
      }
    }
    const cluster1 = important[0];
    const cluster2 = important.length > 1 ? important[1] : null;
    const hybrid = isHybridChart(cluster1, cluster2);
    const tech = cluster1.Mixed;
    let name;
    if (cluster1.SpecificTypes.length > 0 && cluster1.SpecificTypes[0][1] > 0.05) {
      name = cluster1.SpecificTypes[0][0];
    } else if (cluster1.SpecificTypes.length >= 2 && cluster1.SpecificTypes[0][0] === "Jumpstream" && cluster1.SpecificTypes[1][0] === "Handstream") {
      const a1 = cluster1.SpecificTypes[0][1];
      const a2 = cluster1.SpecificTypes[1][1];
      name = a2 / a1 > PATTERNS_CONFIG.CATEGORY_JS_HS_SECONDARY_RATIO ? "Jumpstream/Handstream" : cluster1.Pattern;
    } else {
      name = cluster1.Pattern;
    }
    return `${name}${hybrid ? " Hybrid" : ""}${tech ? " Tech" : ""}`;
  }

  // build/mma/ManiaMapAnalyser by Leo_Black/js/patterns/summary.js
  var LN_CORE_PATTERNS = /* @__PURE__ */ new Set(["Coordination", "Density", "Wildcard"]);
  function hbRowRatio(chart) {
    const rows = chart?.Notes || [];
    if (!rows.length) return 0;
    let hbRows = 0;
    for (const row of rows) {
      const data = Array.isArray(row?.Data) ? row.Data : [];
      const hasHead = data.some((n) => n === NoteType.HOLDHEAD);
      const hasNormal = data.some((n) => n === NoteType.NORMAL);
      if (hasHead && hasNormal) {
        hbRows += 1;
      }
    }
    return hbRows / rows.length;
  }
  function resolveModeTag(lnRatio, hbRatio) {
    const tag = modeTagFromLnRatio(lnRatio);
    if (tag !== "Mix") return tag;
    if (hbRatio >= PATTERNS_CONFIG.HB_ROW_RATIO_THRESHOLD) return "HB";
    return "Mix";
  }
  function fromChart(chart) {
    const lnRatio = lnPercent(chart);
    const hbRatio = hbRowRatio(chart);
    const modeTag = resolveModeTag(lnRatio, hbRatio);
    let patterns2 = find(chart);
    if (modeTag === "RC") {
      patterns2 = patterns2.filter((p) => !LN_CORE_PATTERNS.has(p.Pattern));
    }
    const clusters = calculateClusteredPatterns(patterns2, { modeTag }).filter((c) => c.BPM > 25 || c.BPM === 0).sort((a, b) => b.Amount - a.Amount);
    function canBePruned(cluster) {
      for (const other of clusters) {
        if (other.Pattern === cluster.Pattern && other.Amount * 0.5 > cluster.Amount && other.BPM > cluster.BPM) {
          return true;
        }
      }
      return false;
    }
    const filtered = clusters.filter((c) => !canBePruned(c));
    const prunedClusters = [];
    for (const pattern of CORE_PATTERN_LIST) {
      prunedClusters.push(...filtered.filter((c) => c.Pattern === pattern).slice(0, 3));
    }
    prunedClusters.sort((a, b) => b.Importance - a.Importance);
    const svAmount = svTime(chart);
    const category = categoriseChart(chart.Keys, prunedClusters, svAmount);
    return {
      Clusters: prunedClusters,
      Category: category,
      LNPercent: lnRatio,
      HBRowRatio: hbRatio,
      ModeTag: modeTag,
      SVAmount: svAmount,
      Duration: chart.LastNote - chart.FirstNote,
      get ImportantClusters() {
        if (!this.Clusters.length) return [];
        const importance = this.Clusters[0].Importance;
        const out = [];
        for (const c of this.Clusters) {
          if (c.Importance / importance > PATTERNS_CONFIG.IMPORTANT_CLUSTER_RATIO) out.push(c);
          else break;
        }
        return out;
      }
    };
  }

  // build/mma/ManiaMapAnalyser by Leo_Black/js/patterns/service.js
  function analyzePatternFromText(osuText, rate = 1) {
    void rate;
    const chart = parseOsuManiaFromText(osuText);
    const report = fromChart(chart);
    return {
      report,
      topFiveClusters: report.Clusters.slice(0, 5)
    };
  }

  // build/mma/ManiaMapAnalyser by Leo_Black/js/rework/reworkMathCore.js
  var BREAK_ZERO_THRESHOLD_MS = 400;
  var GRAPH_RESAMPLE_INTERVAL_MS = 100;
  var SMOOTH_SIGMA_MS = 800;
  function bisectLeft(arr, target) {
    let lo = 0;
    let hi = arr.length;
    while (lo < hi) {
      const mid = lo + hi >> 1;
      if (arr[mid] < target) lo = mid + 1;
      else hi = mid;
    }
    return lo;
  }
  function bisectRight2(arr, target) {
    let lo = 0;
    let hi = arr.length;
    while (lo < hi) {
      const mid = lo + hi >> 1;
      if (arr[mid] <= target) lo = mid + 1;
      else hi = mid;
    }
    return lo;
  }
  function cumulativeSum(x, f) {
    const F = new Float64Array(x.length);
    for (let i = 1; i < x.length; i += 1) {
      F[i] = F[i - 1] + f[i - 1] * (x[i] - x[i - 1]);
    }
    return F;
  }
  function queryCumsum(q, x, F, f) {
    if (q <= x[0]) return 0;
    if (q >= x[x.length - 1]) return F[F.length - 1];
    const i = bisectRight2(x, q) - 1;
    return F[i] + f[i] * (q - x[i]);
  }
  function smoothOnCorners(x, f, window, scale = 1, mode = "sum") {
    const F = cumulativeSum(x, f);
    const g = new Float64Array(f.length);
    for (let i = 0; i < x.length; i += 1) {
      const s = x[i];
      const a = Math.max(s - window, x[0]);
      const b = Math.min(s + window, x[x.length - 1]);
      const val = queryCumsum(b, x, F, f) - queryCumsum(a, x, F, f);
      if (mode === "avg") {
        g[i] = b - a > 0 ? val / (b - a) : 0;
      } else {
        g[i] = scale * val;
      }
    }
    return g;
  }
  function interpValues(newX, oldX, oldVals) {
    const out = new Float64Array(newX.length);
    let idx = 0;
    for (let i = 0; i < newX.length; i += 1) {
      const x = newX[i];
      if (x <= oldX[0]) {
        out[i] = oldVals[0];
        continue;
      }
      if (x >= oldX[oldX.length - 1]) {
        out[i] = oldVals[oldVals.length - 1];
        continue;
      }
      while (idx + 1 < oldX.length && oldX[idx + 1] < x) {
        idx += 1;
      }
      const x0 = oldX[idx];
      const x1 = oldX[idx + 1];
      const y0 = oldVals[idx];
      const y1 = oldVals[idx + 1];
      if (x1 === x0) {
        out[i] = y0;
        continue;
      }
      const t = (x - x0) / (x1 - x0);
      out[i] = y0 + t * (y1 - y0);
    }
    return out;
  }
  function stepInterp(newX, oldX, oldVals) {
    const out = new Float64Array(newX.length);
    let idx = 0;
    for (let i = 0; i < newX.length; i += 1) {
      const x = newX[i];
      while (idx + 1 < oldX.length && oldX[idx + 1] <= x) {
        idx += 1;
      }
      const clamped = Math.max(0, Math.min(idx, oldVals.length - 1));
      out[i] = oldVals[clamped];
    }
    return out;
  }
  function gaussianFilter1d(data, sigmaSamples) {
    if (!Number.isFinite(sigmaSamples) || sigmaSamples <= 0) {
      return Array.from(data);
    }
    const radius = Math.max(1, Math.trunc(4 * sigmaSamples + 0.5));
    const kernelSize = radius * 2 + 1;
    const kernel = new Float64Array(kernelSize);
    let kernelSum = 0;
    for (let i = -radius; i <= radius; i += 1) {
      const v = Math.exp(-0.5 * (i / sigmaSamples) ** 2);
      kernel[i + radius] = v;
      kernelSum += v;
    }
    for (let i = 0; i < kernelSize; i += 1) {
      kernel[i] /= kernelSum;
    }
    const padded = new Float64Array(data.length + radius * 2);
    for (let i = 0; i < data.length; i += 1) {
      padded[i + radius] = data[i];
    }
    const out = new Float64Array(data.length);
    for (let i = 0; i < data.length; i += 1) {
      let acc = 0;
      for (let k = 0; k < kernelSize; k += 1) {
        acc += padded[i + k] * kernel[k];
      }
      out[i] = acc;
    }
    return Array.from(out);
  }
  function rescaleHigh(sr) {
    if (sr <= 9) return sr;
    return 9 + (sr - 9) * (1 / 1.2);
  }
  function mergeByHead(a, b) {
    const result = [];
    let i = 0;
    let j = 0;
    while (i < a.length && j < b.length) {
      if (a[i][1] <= b[j][1]) {
        result.push(a[i]);
        i += 1;
      } else {
        result.push(b[j]);
        j += 1;
      }
    }
    while (i < a.length) {
      result.push(a[i]);
      i += 1;
    }
    while (j < b.length) {
      result.push(b[j]);
      j += 1;
    }
    return result;
  }
  function computeCAndKs(K, noteSeq, keyUsage, baseCorners) {
    const noteHitTimes = noteSeq.map((n) => n[1]).sort((a, b) => a - b);
    const CStep = new Float64Array(baseCorners.length);
    let lo = 0;
    let hi = 0;
    for (let i = 0; i < baseCorners.length; i += 1) {
      const s = baseCorners[i];
      const low = s - 500;
      const high = s + 500;
      while (lo < noteHitTimes.length && noteHitTimes[lo] < low) {
        lo += 1;
      }
      while (hi < noteHitTimes.length && noteHitTimes[hi] < high) {
        hi += 1;
      }
      CStep[i] = hi - lo;
    }
    const KsStep = new Float64Array(baseCorners.length);
    for (let i = 0; i < baseCorners.length; i += 1) {
      let count = 0;
      for (let k = 0; k < K; k += 1) {
        if (keyUsage[k][i]) count += 1;
      }
      KsStep[i] = Math.max(count, 1);
    }
    return { CStep, KsStep };
  }
  function applyProximityEnvelope(allCorners, DAll, noteSeq) {
    if (!noteSeq.length) {
      return Array.from(DAll);
    }
    const noteTimes = noteSeq.map((n) => Number(n[1])).filter((v) => Number.isFinite(v)).sort((a, b) => a - b);
    if (!noteTimes.length) {
      return Array.from(DAll);
    }
    const proximityFadeMs = 500;
    const out = new Float64Array(allCorners.length);
    for (let i = 0; i < allCorners.length; i += 1) {
      const t = allCorners[i];
      const idx = bisectLeft(noteTimes, t);
      const after = idx < noteTimes.length ? Math.abs(noteTimes[idx] - t) : Number.POSITIVE_INFINITY;
      const before = idx > 0 ? Math.abs(noteTimes[idx - 1] - t) : Number.POSITIVE_INFINITY;
      const d = Math.min(after, before);
      const ratio = Math.max(0, Math.min(d / proximityFadeMs, 1));
      const envelope = 0.5 * (1 + Math.cos(Math.PI * ratio));
      out[i] = DAll[i] * envelope;
    }
    return Array.from(out);
  }
  function smoothDForGraph(allCorners, DAll, noteSeq) {
    if (!allCorners.length || !DAll.length) {
      return [];
    }
    const tStart = allCorners[0];
    const tEnd = allCorners[allCorners.length - 1];
    const uniformTimes = [];
    for (let t = tStart; t <= tEnd + GRAPH_RESAMPLE_INTERVAL_MS; t += GRAPH_RESAMPLE_INTERVAL_MS) {
      uniformTimes.push(t);
    }
    const noteTimes = noteSeq.map((n) => Number(n[1])).filter((v) => Number.isFinite(v)).sort((a, b) => a - b);
    const uniformD = interpValues(uniformTimes, allCorners, DAll);
    if (noteTimes.length) {
      for (let i = 0; i < uniformTimes.length; i += 1) {
        const t = uniformTimes[i];
        const idx = bisectLeft(noteTimes, t);
        const after = idx < noteTimes.length ? Math.abs(noteTimes[idx] - t) : Number.POSITIVE_INFINITY;
        const before = idx > 0 ? Math.abs(noteTimes[idx - 1] - t) : Number.POSITIVE_INFINITY;
        const dist = Math.min(after, before);
        if (dist > BREAK_ZERO_THRESHOLD_MS) {
          uniformD[i] = 0;
        }
      }
    }
    const sigmaSamples = SMOOTH_SIGMA_MS / GRAPH_RESAMPLE_INTERVAL_MS;
    const smoothed = gaussianFilter1d(uniformD, sigmaSamples);
    if (noteTimes.length) {
      for (let i = 0; i < uniformTimes.length; i += 1) {
        const t = uniformTimes[i];
        const idx = bisectLeft(noteTimes, t);
        const after = idx < noteTimes.length ? Math.abs(noteTimes[idx] - t) : Number.POSITIVE_INFINITY;
        const before = idx > 0 ? Math.abs(noteTimes[idx - 1] - t) : Number.POSITIVE_INFINITY;
        const dist = Math.min(after, before);
        if (dist > BREAK_ZERO_THRESHOLD_MS) {
          smoothed[i] = 0;
        }
      }
    }
    return Array.from(interpValues(allCorners, uniformTimes, smoothed));
  }
  var jackNerfer = (delta) => 1 - 7e-5 * (0.15 + Math.abs(delta - 0.08)) ** -4;
  var targetPercentiles = [0.945, 0.935, 0.925, 0.915, 0.845, 0.835, 0.825, 0.815];

  // build/mma/ManiaMapAnalyser by Leo_Black/js/rework/sunnyCore.js
  var crossMatrix = [
    [-1],
    [0.075, 0.075],
    [0.125, 0.05, 0.125],
    [0.125, 0.125, 0.125, 0.125],
    [0.175, 0.25, 0.05, 0.25, 0.175],
    [0.175, 0.25, 0.175, 0.175, 0.25, 0.175],
    [0.225, 0.35, 0.25, 0.05, 0.25, 0.35, 0.225],
    [0.225, 0.35, 0.25, 0.225, 0.225, 0.25, 0.35, 0.225],
    [0.275, 0.45, 0.35, 0.25, 0.05, 0.25, 0.35, 0.45, 0.275],
    [0.275, 0.45, 0.35, 0.25, 0.275, 0.275, 0.25, 0.35, 0.45, 0.275],
    [0.325, 0.55, 0.45, 0.35, 0.25, 0.05, 0.25, 0.35, 0.45, 0.55, 0.325]
  ];
  function findNextNoteInColumn(note, times, noteSeqByColumn) {
    const k = note[0];
    const h = note[1];
    const idx = bisectLeft(times, h);
    return idx + 1 < noteSeqByColumn[k].length ? noteSeqByColumn[k][idx + 1] : [0, 1e9, 1e9];
  }
  function cloneOsuParser(src) {
    const p = new OsuFileParser("");
    p.od = src.od;
    p.columnCount = src.columnCount;
    p.columns = [...src.columns];
    p.noteStarts = [...src.noteStarts];
    p.noteEnds = [...src.noteEnds];
    p.noteTypes = [...src.noteTypes];
    p.gameMode = src.gameMode;
    p.status = src.status;
    p.lnRatio = src.lnRatio;
    p.metaData = { ...src.metaData };
    p.breaks = src.breaks.map((b) => [...b]);
    p.objectIntervals = src.objectIntervals.map((o) => [...o]);
    p.timingPoints = src.timingPoints.map((tp) => [...tp]);
    return p;
  }
  function getCorners(T, noteSeq) {
    const cornersBase = /* @__PURE__ */ new Set();
    for (const [, h, t] of noteSeq) {
      cornersBase.add(h);
      if (t >= 0) cornersBase.add(t);
    }
    const copyBase = [...cornersBase];
    for (const s of copyBase) {
      cornersBase.add(s + 501);
      cornersBase.add(s - 499);
      cornersBase.add(s + 1);
    }
    cornersBase.add(0);
    cornersBase.add(T);
    const baseCorners = [...cornersBase].filter((s) => s >= 0 && s <= T).sort((a, b) => a - b);
    const cornersA = /* @__PURE__ */ new Set();
    for (const [, h, t] of noteSeq) {
      cornersA.add(h);
      if (t >= 0) cornersA.add(t);
    }
    const copyA = [...cornersA];
    for (const s of copyA) {
      cornersA.add(s + 1e3);
      cornersA.add(s - 1e3);
    }
    cornersA.add(0);
    cornersA.add(T);
    const ACorners = [...cornersA].filter((s) => s >= 0 && s <= T).sort((a, b) => a - b);
    const allCorners = [.../* @__PURE__ */ new Set([...baseCorners, ...ACorners])].sort((a, b) => a - b);
    return { allCorners, baseCorners, ACorners };
  }
  function getKeyUsage(K, T, noteSeq, baseCorners) {
    const keyUsage = {};
    for (let k = 0; k < K; k += 1) {
      keyUsage[k] = new Array(baseCorners.length).fill(false);
    }
    for (const [k, h, t] of noteSeq) {
      const startTime = Math.max(h - 150, 0);
      const endTime = t < 0 ? h + 150 : Math.min(t + 150, T - 1);
      const leftIdx = bisectLeft(baseCorners, startTime);
      const rightIdx = bisectLeft(baseCorners, endTime);
      for (let idx = leftIdx; idx < rightIdx; idx += 1) {
        keyUsage[k][idx] = true;
      }
    }
    return keyUsage;
  }
  function computeAnchor(K, keyUsage400, baseCorners) {
    const anchor = new Array(baseCorners.length).fill(0);
    for (let idx = 0; idx < baseCorners.length; idx += 1) {
      const counts = new Array(K).fill(0).map((_, k) => keyUsage400[k][idx]);
      counts.sort((a, b) => b - a);
      const nonZeroCounts = counts.filter((v) => v !== 0);
      if (nonZeroCounts.length > 1) {
        let walk = 0;
        let maxWalk = 0;
        for (let i = 0; i < nonZeroCounts.length - 1; i += 1) {
          walk += nonZeroCounts[i] * (1 - 4 * (0.5 - nonZeroCounts[i + 1] / nonZeroCounts[i]) ** 2);
          maxWalk += nonZeroCounts[i];
        }
        anchor[idx] = walk / maxWalk;
      } else {
        anchor[idx] = 0;
      }
    }
    for (let i = 0; i < anchor.length; i += 1) {
      anchor[i] = 1 + Math.min(anchor[i] - 0.18, 5 * (anchor[i] - 0.22) ** 3);
    }
    return anchor;
  }
  function lnBodiesCountSparseRepresentation(lnSeq, T) {
    const diff = /* @__PURE__ */ new Map();
    for (const [, h, t] of lnSeq) {
      const t0 = Math.min(h + 60, t);
      const t1 = Math.min(h + 120, t);
      diff.set(t0, (diff.get(t0) || 0) + 1.3);
      diff.set(t1, (diff.get(t1) || 0) + (-1.3 + 1));
      diff.set(t, (diff.get(t) || 0) - 1);
    }
    const pointsSet = /* @__PURE__ */ new Set([0, T]);
    for (const k of diff.keys()) pointsSet.add(k);
    const points = [...pointsSet].sort((a, b) => a - b);
    const values = [];
    const cumsum = [0];
    let curr = 0;
    for (let i = 0; i < points.length - 1; i += 1) {
      const t = points[i];
      if (diff.has(t)) curr += diff.get(t);
      const v = Math.min(curr, 2.5 + 0.5 * curr);
      values.push(v);
      const segLength = points[i + 1] - points[i];
      cumsum.push(cumsum[cumsum.length - 1] + segLength * v);
    }
    return { points, values, cumsum };
  }
  function lnSum(tStart, tEnd, sparseRep) {
    const { points, values, cumsum } = sparseRep;
    if (tEnd <= tStart) return 0;
    if (tEnd <= points[0] || tStart >= points[points.length - 1]) return 0;
    const s = Math.max(tStart, points[0]);
    const e = Math.min(tEnd, points[points.length - 1]);
    const i = Math.max(0, bisectRight2(points, s) - 1);
    const j = Math.max(0, bisectRight2(points, e) - 1);
    if (i === j) {
      return (e - s) * (values[i] || 0);
    }
    let total = (points[i + 1] - s) * (values[i] || 0);
    total += cumsum[j] - cumsum[i + 1];
    total += (e - points[j]) * (values[j] || 0);
    return total;
  }
  function computeXbar(K, x, noteSeqByColumn, activeColumns, baseCorners) {
    if (K < 1 || K > 10) {
      return new Array(baseCorners.length).fill(0);
    }
    const Xks = {};
    const fastCross = {};
    for (let k = 0; k <= K; k += 1) {
      Xks[k] = new Array(baseCorners.length).fill(0);
      fastCross[k] = new Array(baseCorners.length).fill(0);
    }
    const crossCoeff = crossMatrix[K];
    for (let k = 0; k <= K; k += 1) {
      let notesInPair = [];
      if (k === 0) {
        notesInPair = noteSeqByColumn[0] || [];
      } else if (k === K) {
        notesInPair = noteSeqByColumn[K - 1] || [];
      } else {
        notesInPair = mergeByHead(noteSeqByColumn[k - 1] || [], noteSeqByColumn[k] || []);
      }
      for (let i = 1; i < notesInPair.length; i += 1) {
        const start = notesInPair[i - 1][1];
        const end = notesInPair[i][1];
        const idxStart = bisectLeft(baseCorners, start);
        const idxEnd = bisectLeft(baseCorners, end);
        if (idxStart >= idxEnd) continue;
        const delta = 1e-3 * (end - start);
        let val = 0.16 * Math.max(x, delta) ** -2;
        const leftActive = activeColumns[Math.min(idxStart, activeColumns.length - 1)] || [];
        const rightActive = activeColumns[Math.min(idxEnd, activeColumns.length - 1)] || [];
        if (!leftActive.includes(k - 1) && !rightActive.includes(k - 1) || !leftActive.includes(k) && !rightActive.includes(k)) {
          val *= 1 - crossCoeff[k];
        }
        const fast = Math.max(0, 0.4 * Math.max(delta, 0.06, 0.75 * x) ** -2 - 80);
        for (let idx = idxStart; idx < idxEnd; idx += 1) {
          Xks[k][idx] = val;
          fastCross[k][idx] = fast;
        }
      }
    }
    const xBase = new Array(baseCorners.length).fill(0);
    for (let i = 0; i < baseCorners.length; i += 1) {
      let sum1 = 0;
      for (let k = 0; k <= K; k += 1) {
        sum1 += Xks[k][i] * crossCoeff[k];
      }
      let sum2 = 0;
      for (let k = 0; k < K; k += 1) {
        sum2 += Math.sqrt(
          fastCross[k][i] * crossCoeff[k] * fastCross[k + 1][i] * crossCoeff[k + 1]
        );
      }
      xBase[i] = sum1 + sum2;
    }
    return smoothOnCorners(baseCorners, xBase, 500, 1e-3, "sum");
  }
  function computeAbar(K, activeColumns, deltaKs, ACorners, baseCorners) {
    const dks = {};
    for (let k = 0; k < K - 1; k += 1) {
      dks[k] = new Array(baseCorners.length).fill(0);
    }
    for (let i = 0; i < baseCorners.length; i += 1) {
      const cols = activeColumns[i] || [];
      for (let j = 0; j < cols.length - 1; j += 1) {
        const k0 = cols[j];
        const k1 = cols[j + 1];
        dks[k0][i] = Math.abs(deltaKs[k0][i] - deltaKs[k1][i]) + 0.4 * Math.max(0, Math.max(deltaKs[k0][i], deltaKs[k1][i]) - 0.11);
      }
    }
    const aStep = new Array(ACorners.length).fill(1);
    for (let i = 0; i < ACorners.length; i += 1) {
      const s = ACorners[i];
      let idx = bisectLeft(baseCorners, s);
      if (idx >= baseCorners.length) idx = baseCorners.length - 1;
      const cols = activeColumns[idx] || [];
      for (let j = 0; j < cols.length - 1; j += 1) {
        const k0 = cols[j];
        const k1 = cols[j + 1];
        const dVal = dks[k0][idx];
        if (dVal < 0.02) {
          aStep[i] *= Math.min(0.75 + 0.5 * Math.max(deltaKs[k0][idx], deltaKs[k1][idx]), 1);
        } else if (dVal < 0.07) {
          aStep[i] *= Math.min(0.65 + 5 * dVal + 0.5 * Math.max(deltaKs[k0][idx], deltaKs[k1][idx]), 1);
        }
      }
    }
    return smoothOnCorners(ACorners, aStep, 250, 1, "avg");
  }
  function computeRbar(K, x, noteSeqByColumn, tailSeq, baseCorners) {
    const RStep = new Array(baseCorners.length).fill(0);
    const timesByColumn = {};
    for (let i = 0; i < K; i += 1) {
      timesByColumn[i] = (noteSeqByColumn[i] || []).map((note) => note[1]);
    }
    const IList = [];
    for (let i = 0; i < tailSeq.length; i += 1) {
      const [k, hI, tI] = tailSeq[i];
      const [, hJ] = findNextNoteInColumn([k, hI, tI], timesByColumn[k], noteSeqByColumn);
      const I_h = 1e-3 * Math.abs(tI - hI - 80) / x;
      const I_t = 1e-3 * Math.abs(hJ - tI - 80) / x;
      IList.push(2 / (2 + Math.exp(-5 * (I_h - 0.75)) + Math.exp(-5 * (I_t - 0.75))));
    }
    for (let i = 0; i < tailSeq.length - 1; i += 1) {
      const tStart = tailSeq[i][2];
      const tEnd = tailSeq[i + 1][2];
      const leftIdx = bisectLeft(baseCorners, tStart);
      const rightIdx = bisectLeft(baseCorners, tEnd);
      if (leftIdx >= rightIdx) continue;
      const deltaR = 1e-3 * (tEnd - tStart);
      const rValue = 0.08 * deltaR ** -0.5 * x ** -1 * (1 + 0.8 * (IList[i] + IList[i + 1]));
      for (let idx = leftIdx; idx < rightIdx; idx += 1) {
        RStep[idx] = rValue;
      }
    }
    return smoothOnCorners(baseCorners, RStep, 500, 1e-3, "sum");
  }

  // build/mma/ManiaMapAnalyser by Leo_Black/js/rework/sunnyAlgorithm.js
  function stepInterp2(newX, oldX, oldVals) {
    const out = new Float64Array(newX.length);
    let idx = 0;
    for (let i = 0; i < newX.length; i += 1) {
      const x = newX[i];
      while (idx + 1 < oldX.length && oldX[idx + 1] < x) {
        idx += 1;
      }
      const clamped = Math.max(0, Math.min(idx, oldVals.length - 1));
      out[i] = oldVals[clamped];
    }
    return out;
  }
  function preprocessFile(osuText, speedRate, odFlag, cvtFlag, parsed = null) {
    const needsConvert = Boolean(cvtFlag) && (String(cvtFlag).includes("IN") || String(cvtFlag).includes("HO"));
    const pObj = parsed ? needsConvert ? cloneOsuParser(parsed) : parsed : (() => {
      const p2 = new OsuFileParser(osuText);
      p2.process();
      return p2;
    })();
    let p = pObj.getParsedData();
    let lnRatio = p.lnRatio;
    const totalNotes = p.columns.length;
    if (cvtFlag) {
      if (String(cvtFlag).includes("IN")) {
        try {
          pObj.modIN();
          lnRatio = pObj.getLNRatio();
        } catch {
        }
      }
      if (String(cvtFlag).includes("HO")) {
        try {
          pObj.modHO();
          lnRatio = pObj.getLNRatio();
        } catch {
        }
      }
    }
    if (!parsed) {
      pObj.noteTimes = pObj.getNoteTimes();
      pObj.objectIntervals = pObj.getObjectIntervals();
    }
    p = pObj.getParsedData();
    lnRatio = pObj.getLNRatio();
    const columnCount2 = pObj.getColumnCount();
    if (p.status === "Fail") {
      return {
        status: "Fail",
        x: 0,
        K: 0,
        T: 0,
        noteSeq: [],
        noteSeqByColumn: [],
        lnSeq: [],
        tailSeq: [],
        lnSeqByColumn: [],
        lnRatio,
        columnCount: columnCount2
      };
    }
    if (p.status === "NotMania") {
      return {
        status: "NotMania",
        x: 0,
        K: 0,
        T: 0,
        noteSeq: [],
        noteSeqByColumn: [],
        lnSeq: [],
        tailSeq: [],
        lnSeqByColumn: [],
        lnRatio,
        columnCount: columnCount2
      };
    }
    let od = 0;
    if (odFlag == null) {
      od = p.od;
    } else if (odFlag === "HR") {
      od = 6.462 + 0.715 * p.od;
    } else if (odFlag === "EZ") {
      od = -20.761 + 2.566 * p.od;
    } else {
      od = Number.parseFloat(odFlag);
      if (!Number.isFinite(od)) {
        od = p.od;
      }
    }
    const timeScale = speedRate !== 0 ? 1 / speedRate : 1;
    const noteSeq = [];
    for (let i = 0; i < p.columns.length; i += 1) {
      const k = p.columns[i];
      let h = p.noteStarts[i];
      let t = (p.noteTypes[i] & 128) !== 0 ? p.noteEnds[i] : -1;
      h = Math.floor(h * timeScale);
      t = t >= 0 ? Math.floor(t * timeScale) : t;
      noteSeq.push([k, h, t]);
    }
    let x = 0.3 * Math.sqrt((64.5 - Math.ceil(od * 3)) / 500);
    x = Math.min(x, 0.6 * (x - 0.09) + 0.09);
    noteSeq.sort((a, b) => {
      if (a[1] !== b[1]) return a[1] - b[1];
      return a[0] - b[0];
    });
    noteSeq.shift();
    const K = p.columnCount;
    const noteSeqByColumn = Array.from({ length: K }, () => []);
    for (const n of noteSeq) {
      const col = n[0];
      if (col >= 0 && col < K) noteSeqByColumn[col].push(n);
    }
    const lnSeq = noteSeq.filter((n) => n[2] >= 0);
    const tailSeq = [...lnSeq].sort((a, b) => a[2] - b[2]);
    const lnSeqByColumn = Array.from({ length: K }, () => []);
    for (const n of lnSeq) {
      const col = n[0];
      if (col >= 0 && col < K) lnSeqByColumn[col].push(n);
    }
    const maxHead = noteSeq.length ? Math.max(...noteSeq.map((n) => n[1])) : 0;
    const maxTail = noteSeq.length ? Math.max(...noteSeq.map((n) => n[2])) : 0;
    const T = Math.max(maxHead, maxTail) + 1;
    return {
      status: "OK",
      x,
      K,
      T,
      noteSeq,
      noteSeqByColumn,
      lnSeq,
      tailSeq,
      lnSeqByColumn,
      lnRatio,
      columnCount: columnCount2,
      totalNotes
    };
  }
  function getKeyUsage400(K, T, noteSeq, baseCorners) {
    const keyUsage400 = {};
    for (let k = 0; k < K; k += 1) {
      keyUsage400[k] = new Array(baseCorners.length).fill(0);
    }
    const cornerCoeff = 3.75 / 400 ** 2;
    for (const [k, h, t] of noteSeq) {
      const startTime = Math.max(h, 0);
      const endTime = t < 0 ? h : Math.min(t, T - 1);
      const left400Idx = bisectLeft(baseCorners, startTime - 400);
      const leftIdx = bisectLeft(baseCorners, startTime);
      const rightIdx = bisectLeft(baseCorners, endTime);
      const right400Idx = bisectLeft(baseCorners, endTime + 400);
      const rampValue = 3.75 + Math.min(endTime - startTime, 1500) / 150;
      for (let idx = leftIdx; idx < rightIdx; idx += 1) {
        keyUsage400[k][idx] += rampValue;
      }
      for (let idx = left400Idx; idx < leftIdx; idx += 1) {
        keyUsage400[k][idx] += 3.75 - cornerCoeff * (baseCorners[idx] - startTime) ** 2;
      }
      for (let idx = rightIdx; idx < right400Idx; idx += 1) {
        keyUsage400[k][idx] += 3.75 - cornerCoeff * Math.abs(baseCorners[idx] - endTime) ** 2;
      }
    }
    return keyUsage400;
  }
  function computeJbar(K, x, noteSeqByColumn, baseCorners) {
    const Jks = {};
    const deltaKs = {};
    for (let k = 0; k < K; k += 1) {
      Jks[k] = new Array(baseCorners.length).fill(0);
      deltaKs[k] = new Array(baseCorners.length).fill(1e9);
    }
    for (let k = 0; k < K; k += 1) {
      const notes = noteSeqByColumn[k] || [];
      for (let i = 0; i < notes.length - 1; i += 1) {
        const start = notes[i][1];
        const end = notes[i + 1][1];
        const leftIdx = bisectLeft(baseCorners, start);
        const rightIdx = bisectLeft(baseCorners, end);
        if (leftIdx >= rightIdx) continue;
        const delta = 1e-3 * (end - start);
        const val = delta ** -1 * (delta + 0.11 * x ** 0.25) ** -1;
        const jVal = val * jackNerfer(delta);
        for (let idx = leftIdx; idx < rightIdx; idx += 1) {
          Jks[k][idx] = jVal;
          deltaKs[k][idx] = delta;
        }
      }
    }
    const JbarKs = {};
    for (let k = 0; k < K; k += 1) {
      JbarKs[k] = smoothOnCorners(baseCorners, Jks[k], 500, 1e-3, "sum");
    }
    const Jbar = new Array(baseCorners.length).fill(0);
    for (let i = 0; i < baseCorners.length; i += 1) {
      let num = 0;
      let den = 0;
      for (let k = 0; k < K; k += 1) {
        const v = JbarKs[k][i];
        const w = 1 / deltaKs[k][i];
        num += Math.max(v, 0) ** 5 * w;
        den += w;
      }
      const raw = num / Math.max(1e-9, den);
      Jbar[i] = raw ** (1 / 5);
    }
    return { deltaKs, Jbar };
  }
  function computePbar(x, noteSeq, lnRep, anchor, baseCorners) {
    const streamBooster = (delta) => {
      const expr = 7.5 / delta;
      if (160 < expr && expr < 360) {
        return 1 + 17e-8 * (expr - 160) * (expr - 360) ** 2;
      }
      return 1;
    };
    const pStep = new Array(baseCorners.length).fill(0);
    for (let i = 0; i < noteSeq.length - 1; i += 1) {
      const hL = noteSeq[i][1];
      const hR = noteSeq[i + 1][1];
      const deltaTime = hR - hL;
      if (deltaTime < 1e-9) {
        const spike = 1e3 * (0.02 * (4 / x - 24)) ** 0.25;
        const leftIdx2 = bisectLeft(baseCorners, hL);
        const rightIdx2 = bisectRight2(baseCorners, hL);
        for (let idx = leftIdx2; idx < rightIdx2; idx += 1) {
          pStep[idx] += spike;
        }
        continue;
      }
      const leftIdx = bisectLeft(baseCorners, hL);
      const rightIdx = bisectLeft(baseCorners, hR);
      if (leftIdx >= rightIdx) continue;
      const delta = 1e-3 * deltaTime;
      const v = 1 + 6 * 1e-3 * lnSum(hL, hR, lnRep);
      const bVal = streamBooster(delta);
      let inc = 0;
      if (delta < 2 * x / 3) {
        inc = delta ** -1 * (0.08 * x ** -1 * (1 - 24 * x ** -1 * (delta - x / 2) ** 2)) ** 0.25 * Math.max(bVal, v);
      } else {
        inc = delta ** -1 * (0.08 * x ** -1 * (1 - 24 * x ** -1 * (x / 6) ** 2)) ** 0.25 * Math.max(bVal, v);
      }
      const incMax = Math.max(inc, inc * 2 - 10);
      for (let idx = leftIdx; idx < rightIdx; idx += 1) {
        pStep[idx] += Math.min(inc * anchor[idx], incMax);
      }
    }
    return smoothOnCorners(baseCorners, pStep, 500, 1e-3, "sum");
  }
  function computeCAndKs2(K, noteSeq, keyUsage, baseCorners) {
    const noteHitTimes = noteSeq.map((n) => n[1]).sort((a, b) => a - b);
    const noteHitTimesV2 = noteSeq.flatMap((n) => n[2] >= 0 ? [n[1], n[2]] : [n[1]]).sort((a, b) => a - b);
    const CStep = new Float64Array(baseCorners.length);
    const CStepV2 = new Float64Array(baseCorners.length);
    let lo = 0;
    let hi = 0;
    let lo2 = 0;
    let hi2 = 0;
    for (let i = 0; i < baseCorners.length; i += 1) {
      const s = baseCorners[i];
      const low = s - 500;
      const high = s + 500;
      while (lo < noteHitTimes.length && noteHitTimes[lo] < low) {
        lo += 1;
      }
      while (hi < noteHitTimes.length && noteHitTimes[hi] < high) {
        hi += 1;
      }
      CStep[i] = hi - lo;
      while (lo2 < noteHitTimesV2.length && noteHitTimesV2[lo2] < low) {
        lo2 += 1;
      }
      while (hi2 < noteHitTimesV2.length && noteHitTimesV2[hi2] < high) {
        hi2 += 1;
      }
      CStepV2[i] = hi2 - lo2;
    }
    const KsStep = new Float64Array(baseCorners.length);
    for (let i = 0; i < baseCorners.length; i += 1) {
      let count = 0;
      for (let k = 0; k < K; k += 1) {
        if (keyUsage[k][i]) count += 1;
      }
      KsStep[i] = Math.max(count, 1);
    }
    return { CStep, CStepV2, KsStep };
  }
  function raoQuadraticEntropyLog(values, logIterations) {
    if (values.length === 0) return 0;
    const counts = /* @__PURE__ */ new Map();
    for (const v of values) counts.set(v, (counts.get(v) ?? 0) + 1);
    const unique = [...counts.keys()];
    const total = values.length;
    const p = unique.map((k) => counts.get(k) / total);
    const n = unique.length;
    let q = 0;
    for (let i = 0; i < n; i += 1) {
      for (let j = 0; j < n; j += 1) {
        let acc = Math.abs(unique[i] - unique[j]);
        for (let k = 0; k < logIterations; k += 1) {
          acc = Math.log(1 + acc);
        }
        q += p[i] * p[j] * acc;
      }
    }
    return q;
  }
  function computeVariety(noteSeq, noteSeqByColumn, keyCount) {
    const tailSorted = [...noteSeq].sort((a, b) => a[2] - b[2]);
    const headGaps = [];
    for (let i = 0; i < noteSeq.length - 1; i += 1) {
      headGaps.push(noteSeq[i + 1][1] - noteSeq[i][1]);
    }
    const tailGaps = [];
    for (let i = 0; i < tailSorted.length - 1; i += 1) {
      tailGaps.push(tailSorted[i + 1][2] - tailSorted[i][2]);
    }
    const headVariety = raoQuadraticEntropyLog(headGaps, 1);
    const tailVariety = raoQuadraticEntropyLog(tailGaps, 1);
    const headGapsNew = [];
    for (let k = 0; k < keyCount; k += 1) {
      const heads = noteSeqByColumn[k] || [];
      for (let i = 0; i < heads.length - 1; i += 1) {
        headGapsNew.push(heads[i + 1][1] - heads[i][1]);
      }
    }
    const colVariety = 2.5 * raoQuadraticEntropyLog(headGapsNew, 2);
    return 0.5 * headVariety + 0.11 * tailVariety + 0.45 * colVariety;
  }
  function computeSwitches(noteSeq, tailSeq, allCorners, ksArr, dAll) {
    const heads = noteSeq.map((n) => n[1]);
    const idxList = heads.map((h) => bisectLeft(allCorners, h));
    const nHead = idxList.length > 1 ? idxList.length - 1 : 0;
    const ksArrAtNote = [];
    const weightsAtNote = [];
    for (let i = 0; i < nHead; i += 1) {
      ksArrAtNote.push(ksArr[idxList[i]]);
      weightsAtNote.push(dAll[idxList[i]]);
    }
    const headGaps = [];
    for (let i = 0; i < heads.length - 1; i += 1) {
      headGaps.push(heads[i + 1] - heads[i]);
    }
    const numHeadGaps = headGaps.length;
    const avgs = new Array(numHeadGaps);
    for (let i = 0; i < numHeadGaps; i += 1) {
      const start = Math.max(0, i - 50);
      const end = Math.min(i + 50, numHeadGaps - 1);
      let sum = 0;
      for (let j = start; j <= end; j += 1) sum += headGaps[j];
      avgs[i] = sum / (end - start + 1);
    }
    let signatureHead = 0;
    for (let i = 0; i < numHeadGaps; i += 1) {
      signatureHead += Math.sqrt(headGaps[i] / avgs[i] / numHeadGaps * weightsAtNote[i]) * Math.pow(ksArrAtNote[i], 0.25);
    }
    let sumRefHead = 0;
    for (let i = 0; i < numHeadGaps; i += 1) {
      sumRefHead += headGaps[i] / avgs[i] * weightsAtNote[i];
    }
    const refSignatureHead = Math.sqrt(sumRefHead);
    const tails = tailSeq.map((n) => n[2]);
    const idxListTails = tails.map((t) => bisectLeft(allCorners, t));
    const nTail = idxListTails.length > 1 ? idxListTails.length - 1 : 0;
    const ksArrAtTail = [];
    const weightsAtTail = [];
    for (let i = 0; i < nTail; i += 1) {
      ksArrAtTail.push(ksArr[idxListTails[i]]);
      weightsAtTail.push(dAll[idxListTails[i]]);
    }
    const tailGaps = [];
    for (let i = 0; i < tails.length - 1; i += 1) {
      tailGaps.push(tails[i + 1] - tails[i]);
    }
    let signatureTail = 0;
    let refSignatureTail = 0;
    if (tails.length > 0 && tails[tails.length - 1] > tails[0] && tailGaps.length > 0) {
      const numTailGaps = tailGaps.length;
      const avgsTail = new Array(numTailGaps);
      for (let i = 0; i < numTailGaps; i += 1) {
        const start = Math.max(0, i - 50);
        const end = Math.min(i + 50, numTailGaps - 1);
        let sum = 0;
        for (let j = start; j <= end; j += 1) sum += tailGaps[j];
        avgsTail[i] = sum / (end - start + 1);
      }
      for (let i = 0; i < numTailGaps; i += 1) {
        signatureTail += Math.sqrt(tailGaps[i] / avgsTail[i] / numTailGaps * weightsAtTail[i]) * Math.pow(ksArrAtTail[i], 0.25);
      }
      let sumRefTail = 0;
      for (let i = 0; i < numTailGaps; i += 1) {
        sumRefTail += tailGaps[i] / avgsTail[i] * weightsAtTail[i];
      }
      refSignatureTail = Math.sqrt(sumRefTail);
    }
    const numerator = signatureHead * numHeadGaps + signatureTail * tailGaps.length;
    const denominator = refSignatureHead * numHeadGaps + refSignatureTail * tailGaps.length;
    return numerator / denominator / 2 + 0.5;
  }
  function calculate(osuText, speedRate = 1, odFlag = null, cvtFlag = null, options = {}, parsed = null) {
    const withGraph = options?.withGraph === true;
    const {
      status,
      x,
      K,
      T,
      noteSeq,
      noteSeqByColumn,
      lnSeq,
      tailSeq,
      lnRatio,
      columnCount: columnCount2,
      totalNotes: rawTotalNotes
    } = preprocessFile(osuText, speedRate, odFlag, cvtFlag, parsed);
    if (status === "Fail") return -1;
    if (status === "NotMania") return -2;
    if (!noteSeq.length || K <= 0) return -1;
    const { allCorners, baseCorners, ACorners } = getCorners(T, noteSeq);
    const keyUsage = getKeyUsage(K, T, noteSeq, baseCorners);
    const activeColumns = baseCorners.map((_, i) => {
      const active = [];
      for (let k = 0; k < K; k += 1) {
        if (keyUsage[k][i]) active.push(k);
      }
      return active;
    });
    const keyUsage400 = getKeyUsage400(K, T, noteSeq, baseCorners);
    const anchor = computeAnchor(K, keyUsage400, baseCorners);
    const { deltaKs, Jbar: JbarBase } = computeJbar(K, x, noteSeqByColumn, baseCorners);
    const Jbar = interpValues(allCorners, baseCorners, JbarBase);
    const XbarBase = computeXbar(K, x, noteSeqByColumn, activeColumns, baseCorners);
    const Xbar = interpValues(allCorners, baseCorners, XbarBase);
    const lnRep = lnBodiesCountSparseRepresentation(lnSeq, T);
    const PbarBase = computePbar(x, noteSeq, lnRep, anchor, baseCorners);
    const Pbar = interpValues(allCorners, baseCorners, PbarBase);
    const AbarBase = computeAbar(K, activeColumns, deltaKs, ACorners, baseCorners);
    const Abar = interpValues(allCorners, ACorners, AbarBase);
    const RbarBase = computeRbar(K, x, noteSeqByColumn, tailSeq, baseCorners);
    const Rbar = interpValues(allCorners, baseCorners, RbarBase);
    const { CStep, CStepV2, KsStep } = computeCAndKs2(K, noteSeq, keyUsage, baseCorners);
    const CArr = stepInterp2(allCorners, baseCorners, CStep);
    const CArrV2 = stepInterp2(allCorners, baseCorners, CStepV2);
    const KsArr = stepInterp2(allCorners, baseCorners, KsStep);
    const DAll = new Array(allCorners.length).fill(0);
    for (let i = 0; i < allCorners.length; i += 1) {
      const leftPart = 0.4 * (Abar[i] ** (3 / KsArr[i]) * Math.min(Jbar[i], 8 + 0.85 * Jbar[i])) ** 1.5;
      const rightPart = 0.6 * (Abar[i] ** (2 / 3) * (0.8 * Pbar[i] + Rbar[i] * 35 / (CArr[i] + 8))) ** 1.5;
      const SAll = (leftPart + rightPart) ** (2 / 3);
      const TAll = Abar[i] ** (3 / KsArr[i]) * Xbar[i] / (Xbar[i] + SAll + 1);
      DAll[i] = 2.7 * SAll ** 0.5 * TAll ** 1.5 + SAll * 0.27;
    }
    const gaps = new Array(allCorners.length).fill(0);
    gaps[0] = (allCorners[1] - allCorners[0]) / 2;
    gaps[gaps.length - 1] = (allCorners[allCorners.length - 1] - allCorners[allCorners.length - 2]) / 2;
    for (let i = 1; i < allCorners.length - 1; i += 1) {
      gaps[i] = (allCorners[i + 1] - allCorners[i - 1]) / 2;
    }
    const effectiveWeights = (options?.classicMod === true ? CArr : CArrV2).map((c, i) => c * gaps[i]);
    const sortedIndices = DAll.map((_, i) => i).sort((a, b) => DAll[a] - DAll[b]);
    const DSorted = sortedIndices.map((i) => DAll[i]);
    const wSorted = sortedIndices.map((i) => effectiveWeights[i]);
    const cumWeights = new Array(wSorted.length).fill(0);
    let running = 0;
    for (let i = 0; i < wSorted.length; i += 1) {
      running += wSorted[i];
      cumWeights[i] = running;
    }
    const totalWeight = cumWeights[cumWeights.length - 1];
    const normCumWeights = cumWeights.map((w) => w / totalWeight);
    const percentileIndices = targetPercentiles.map((p) => bisectLeft(normCumWeights, p));
    const firstGroup = percentileIndices.slice(0, 4).map((idx) => DSorted[Math.min(idx, DSorted.length - 1)]);
    const secondGroup = percentileIndices.slice(4, 8).map((idx) => DSorted[Math.min(idx, DSorted.length - 1)]);
    const percentile93 = firstGroup.reduce((acc, v) => acc + v, 0) / firstGroup.length;
    const percentile83 = secondGroup.reduce((acc, v) => acc + v, 0) / secondGroup.length;
    let num = 0;
    let den = 0;
    for (let i = 0; i < DSorted.length; i += 1) {
      num += DSorted[i] ** 5 * wSorted[i];
      den += wSorted[i];
    }
    const weightedMean = (num / den) ** (1 / 5);
    let sr = 0.88 * percentile93 * 0.25 + 0.94 * percentile83 * 0.2 + weightedMean * 0.55;
    let lnLengthTerm = 0;
    for (const [, h, t] of lnSeq) {
      lnLengthTerm += Math.min(t - h, 1e3) / 200;
    }
    const totalNotes = noteSeq.length + 0.5 * lnLengthTerm;
    sr *= totalNotes / (totalNotes + 60);
    sr = rescaleHigh(sr);
    sr *= 0.975;
    let ppMetrics = null;
    if (options?.withPpMetrics === true) {
      let varianceSumTop = 0;
      for (let i = 0; i < DSorted.length; i += 1) {
        varianceSumTop += Math.pow(Math.pow(DSorted[i], 8) - Math.pow(weightedMean, 8), 2) * wSorted[i];
      }
      const weightedVariance = Math.pow(varianceSumTop / den, 1 / 8);
      const spikiness = den > 0 && weightedMean > 0 ? Math.sqrt(weightedVariance) / weightedMean : 0;
      const switches = computeSwitches(noteSeq, tailSeq, allCorners, KsArr, DAll);
      const variety = computeVariety(noteSeq, noteSeqByColumn, K);
      const accScalar = 0.5 * spikiness + 0.5 * switches;
      ppMetrics = { star: sr, variety, accScalar, totalNotes: rawTotalNotes, spikiness, switches };
    }
    if (withGraph) {
      const DPre = applyProximityEnvelope(allCorners, DAll, noteSeq);
      const DGraph = smoothDForGraph(allCorners, DPre, noteSeq);
      const result = {
        star: sr,
        lnRatio,
        columnCount: columnCount2,
        graph: {
          times: Array.from(allCorners),
          values: DGraph
        }
      };
      if (ppMetrics) result.ppMetrics = ppMetrics;
      return result;
    }
    if (ppMetrics) {
      return { star: sr, lnRatio, columnCount: columnCount2, ppMetrics };
    }
    return [sr, lnRatio, columnCount2];
  }

  // build/mma/ManiaMapAnalyser by Leo_Black/js/estimator/intervals/4k-rc.js
  var rc4K = [
    [1.502, 1.631, "Intro 1 low"],
    [1.631, 1.76, "Intro 1 mid/low"],
    [1.76, 1.89, "Intro 1 mid"],
    [1.89, 2.019, "Intro 1 mid/high"],
    [2.019, 2.148, "Intro 1 high"],
    [2.148, 2.278, "Intro 2 low"],
    [2.278, 2.407, "Intro 2 mid/low"],
    [2.407, 2.502, "Intro 2 mid"],
    [2.502, 2.56, "Intro 2 mid/high"],
    [2.56, 2.619, "Intro 2 high"],
    [2.619, 2.679, "Intro 3 low"],
    [2.679, 2.737, "Intro 3 mid/low"],
    [2.737, 2.821, "Intro 3 mid"],
    [2.821, 2.929, "Intro 3 mid/high"],
    [2.929, 3.037, "Intro 3 high"],
    [3.037, 3.145, "Reform 1 low"],
    [3.145, 3.253, "Reform 1 mid/low"],
    [3.253, 3.346, "Reform 1 mid"],
    [3.346, 3.424, "Reform 1 mid/high"],
    [3.424, 3.503, "Reform 1 high"],
    [3.503, 3.581, "Reform 2 low"],
    [3.581, 3.659, "Reform 2 mid/low"],
    [3.659, 3.701, "Reform 2 mid"],
    [3.701, 3.708, "Reform 2 mid/high"],
    [3.708, 3.714, "Reform 2 high"],
    [3.714, 3.72, "Reform 3 low"],
    [3.72, 3.727, "Reform 3 mid/low"],
    [3.727, 3.81, "Reform 3 mid"],
    [3.81, 3.97, "Reform 3 mid/high"],
    [3.97, 4.13, "Reform 3 high"],
    [4.13, 4.29, "Reform 4 low"],
    [4.29, 4.45, "Reform 4 mid/low"],
    [4.45, 4.569, "Reform 4 mid"],
    [4.569, 4.648, "Reform 4 mid/high"],
    [4.648, 4.726, "Reform 4 high"],
    [4.726, 4.804, "Reform 5 low"],
    [4.804, 4.883, "Reform 5 mid/low"],
    [4.883, 4.972, "Reform 5 mid"],
    [4.972, 5.072, "Reform 5 mid/high"],
    [5.072, 5.173, "Reform 5 high"],
    [5.173, 5.273, "Reform 6 low"],
    [5.273, 5.373, "Reform 6 mid/low"],
    [5.373, 5.441, "Reform 6 mid"],
    [5.441, 5.476, "Reform 6 mid/high"],
    [5.476, 5.511, "Reform 6 high"],
    [5.511, 5.547, "Reform 7 low"],
    [5.547, 5.582, "Reform 7 mid/low"],
    [5.582, 5.646, "Reform 7 mid"],
    [5.646, 5.738, "Reform 7 mid/high"],
    [5.738, 5.829, "Reform 7 high"],
    [5.829, 5.921, "Reform 8 low"],
    [5.921, 6.013, "Reform 8 mid/low"],
    [6.013, 6.069, "Reform 8 mid"],
    [6.069, 6.09, "Reform 8 mid/high"],
    [6.09, 6.11, "Reform 8 high"],
    [6.11, 6.13, "Reform 9 low"],
    [6.13, 6.151, "Reform 9 mid/low"],
    [6.151, 6.205, "Reform 9 mid"],
    [6.205, 6.294, "Reform 9 mid/high"],
    [6.294, 6.382, "Reform 9 high"],
    [6.382, 6.471, "Reform 10 low"],
    [6.471, 6.56, "Reform 10 mid/low"],
    [6.56, 6.616, "Reform 10 mid"],
    [6.616, 6.641, "Reform 10 mid/high"],
    [6.641, 6.666, "Reform 10 high"],
    [6.666, 6.691, "Alpha low"],
    [6.691, 6.716, "Alpha mid/low"],
    [6.716, 6.773, "Alpha mid"],
    [6.773, 6.86, "Alpha mid/high"],
    [6.86, 6.947, "Alpha high"],
    [6.947, 7.034, "Beta low"],
    [7.034, 7.121, "Beta mid/low"],
    [7.121, 7.214, "Beta mid"],
    [7.214, 7.312, "Beta mid/high"],
    [7.312, 7.41, "Beta high"],
    [7.41, 7.509, "Gamma low"],
    [7.509, 7.607, "Gamma mid/low"],
    [7.607, 7.705, "Gamma mid"],
    [7.705, 7.803, "Gamma mid/high"],
    [7.803, 7.901, "Gamma high"],
    [7.901, 8, "Delta low"],
    [8, 8.098, "Delta mid/low"],
    [8.098, 8.244, "Delta mid"],
    [8.244, 8.438, "Delta mid/high"],
    [8.438, 8.631, "Delta high"],
    [8.631, 8.825, "Epsilon low"],
    [8.825, 9.019, "Epsilon mid/low"],
    [9.019, 9.172, "Epsilon mid"],
    [9.172, 9.285, "Epsilon mid/high"],
    [9.285, 9.398, "Epsilon high"],
    [9.398, 9.511, "Emik Zeta low"],
    [9.511, 9.624, "Emik Zeta mid/low"],
    [9.624, 9.742, "Emik Zeta mid"],
    [9.742, 9.867, "Emik Zeta mid/high"],
    [9.867, 9.991, "Emik Zeta high"],
    [9.991, 10.116, "Thaumiel Eta low"],
    [10.116, 10.241, "Thaumiel Eta mid/low"],
    [10.241, 10.358, "Thaumiel Eta mid"],
    [10.358, 10.468, "Thaumiel Eta mid/high"],
    [10.468, 10.578, "Thaumiel Eta high"],
    [10.578, 10.689, "CloverWisp Theta low"],
    [10.689, 10.799, "CloverWisp Theta mid/low"],
    [10.799, 10.909, "CloverWisp Theta mid"],
    [10.909, 11.019, "CloverWisp Theta mid/high"],
    [11.019, 11.129, "CloverWisp Theta high"]
  ];

  // build/mma/ManiaMapAnalyser by Leo_Black/js/estimator/intervals/4k-rc-ext.js
  var rcExt4K = [
    [1.502, 1.631, "Intro 1 low"],
    [1.631, 1.76, "Intro 1 mid/low"],
    [1.76, 1.89, "Intro 1 mid"],
    [1.89, 2.019, "Intro 1 mid/high"],
    [2.019, 2.148, "Intro 1 high"],
    [2.148, 2.278, "Intro 2 low"],
    [2.278, 2.407, "Intro 2 mid/low"],
    [2.407, 2.502, "Intro 2 mid"],
    [2.502, 2.56, "Intro 2 mid/high"],
    [2.56, 2.619, "Intro 2 high"],
    [2.619, 2.679, "Intro 3 low"],
    [2.679, 2.737, "Intro 3 mid/low"],
    [2.737, 2.821, "Intro 3 mid"],
    [2.821, 2.929, "Intro 3 mid/high"],
    [2.929, 3.037, "Intro 3 high"],
    [3.037, 3.145, "Reform 1 low"],
    [3.145, 3.253, "Reform 1 mid/low"],
    [3.253, 3.346, "Reform 1 mid"],
    [3.346, 3.424, "Reform 1 mid/high"],
    [3.424, 3.503, "Reform 1 high"],
    [3.503, 3.581, "Reform 2 low"],
    [3.581, 3.659, "Reform 2 mid/low"],
    [3.659, 3.701, "Reform 2 mid"],
    [3.701, 3.708, "Reform 2 mid/high"],
    [3.708, 3.714, "Reform 2 high"],
    [3.714, 3.72, "Reform 3 low"],
    [3.72, 3.727, "Reform 3 mid/low"],
    [3.727, 3.81, "Reform 3 mid"],
    [3.81, 3.97, "Reform 3 mid/high"],
    [3.97, 4.13, "Reform 3 high"],
    [4.13, 4.29, "Reform 4 low"],
    [4.29, 4.45, "Reform 4 mid/low"],
    [4.45, 4.569, "Reform 4 mid"],
    [4.569, 4.648, "Reform 4 mid/high"],
    [4.648, 4.726, "Reform 4 high"],
    [4.726, 4.804, "Reform 5 low"],
    [4.804, 4.883, "Reform 5 mid/low"],
    [4.883, 4.972, "Reform 5 mid"],
    [4.972, 5.072, "Reform 5 mid/high"],
    [5.072, 5.173, "Reform 5 high"],
    [5.173, 5.273, "Reform 6 low"],
    [5.273, 5.373, "Reform 6 mid/low"],
    [5.373, 5.441, "Reform 6 mid"],
    [5.441, 5.476, "Reform 6 mid/high"],
    [5.476, 5.511, "Reform 6 high"],
    [5.511, 5.547, "Reform 7 low"],
    [5.547, 5.582, "Reform 7 mid/low"],
    [5.582, 5.646, "Reform 7 mid"],
    [5.646, 5.738, "Reform 7 mid/high"],
    [5.738, 5.829, "Reform 7 high"],
    [5.829, 5.921, "Reform 8 low"],
    [5.921, 6.013, "Reform 8 mid/low"],
    [6.013, 6.069, "Reform 8 mid"],
    [6.069, 6.09, "Reform 8 mid/high"],
    [6.09, 6.11, "Reform 8 high"],
    [6.11, 6.13, "Reform 9 low"],
    [6.13, 6.151, "Reform 9 mid/low"],
    [6.151, 6.205, "Reform 9 mid"],
    [6.205, 6.294, "Reform 9 mid/high"],
    [6.294, 6.382, "Reform 9 high"],
    [6.382, 6.471, "Reform 10 low"],
    [6.471, 6.56, "Reform 10 mid/low"],
    [6.56, 6.616, "Reform 10 mid"],
    [6.616, 6.641, "Reform 10 mid/high"],
    [6.641, 6.666, "Reform 10 high"],
    [6.666, 6.691, "Alpha low"],
    [6.691, 6.716, "Alpha mid/low"],
    [6.716, 6.773, "Alpha mid"],
    [6.773, 6.86, "Alpha mid/high"],
    [6.86, 6.947, "Alpha high"],
    [6.947, 7.034, "Beta low"],
    [7.034, 7.121, "Beta mid/low"],
    [7.121, 7.214, "Beta mid"],
    [7.214, 7.312, "Beta mid/high"],
    [7.312, 7.41, "Beta high"],
    [7.41, 7.509, "Gamma low"],
    [7.509, 7.607, "Gamma mid/low"],
    [7.607, 7.705, "Gamma mid"],
    [7.705, 7.803, "Gamma mid/high"],
    [7.803, 7.901, "Gamma high"],
    [7.901, 8, "Delta low"],
    [8, 8.098, "Delta mid/low"],
    [8.098, 8.244, "Delta mid"],
    [8.244, 8.438, "Delta mid/high"],
    [8.438, 8.631, "Delta high"],
    [8.631, 8.825, "Epsilon low"],
    [8.825, 9.019, "Epsilon mid/low"],
    [9.019, 9.172, "Epsilon mid"],
    [9.172, 9.285, "Epsilon mid/high"],
    [9.285, 9.398, "Epsilon high"],
    [9.398, 9.511, "Emik Zeta low"],
    [9.511, 9.624, "Emik Zeta mid/low"],
    [9.624, 9.742, "Emik Zeta mid"],
    [9.742, 9.867, "Emik Zeta mid/high"],
    [9.867, 9.991, "Emik Zeta high"],
    [9.991, 10.116, "Thaumiel Eta low"],
    [10.116, 10.241, "Thaumiel Eta mid/low"],
    [10.241, 10.358, "Thaumiel Eta mid"],
    [10.358, 10.468, "Thaumiel Eta mid/high"],
    [10.468, 10.578, "Thaumiel Eta high"],
    [10.578, 10.689, "CloverWisp Theta low"],
    [10.689, 10.799, "CloverWisp Theta mid/low"],
    [10.799, 10.909, "CloverWisp Theta mid"],
    [10.909, 11.019, "CloverWisp Theta mid/high"],
    [11.019, 11.129, "CloverWisp Theta high"],
    [11.129, 11.544, "Iota low"],
    [11.544, 11.7373, "Iota mid/low"],
    [11.7373, 11.919, "Iota mid"],
    [11.919, 12.0888, "Iota mid/high"],
    [12.0888, 12.2586, "Iota high"],
    [12.2586, 12.4285, "Kappa low"],
    [12.4285, 12.5983, "Kappa mid/low"],
    [12.5983, 12.7319, "Kappa mid"],
    [12.7319, 12.8291, "Kappa mid/high"],
    [12.8291, 12.9264, "Kappa high"],
    [12.9264, 13.0236, "Lambda low"],
    [13.0236, 13.1209, "Lambda mid/low"],
    [13.1209, 13.2368, "Lambda mid"],
    [13.2368, 13.3715, "Lambda mid/high"],
    [13.3715, 13.5061, "Lambda high"],
    [13.5061, 13.6407, "Mu low"],
    [13.6407, 13.7754, "Mu mid/low"],
    [13.7754, 13.952, "Mu mid"],
    [13.952, 14.1707, "Mu mid/high"],
    [14.1707, 14.3894, "Mu high"],
    [14.3894, 14.6081, "Nu low"],
    [14.6081, 14.8268, "Nu mid/low"],
    [14.8268, 15.1225, "Nu mid"],
    [15.1225, 15.4952, "Nu mid/high"],
    [15.4952, 15.8678, "Nu high"],
    [15.8678, 16.2405, "Xi low"],
    [16.2405, 16.6132, "Xi mid/low"],
    [16.6132, 16.837, "Xi mid"],
    [16.837, 16.9121, "Xi mid/high"],
    [16.9121, 16.9871, "Xi high"],
    [16.9871, 17.0621, "Omicron low"],
    [17.0621, 17.1371, "Omicron mid/low"],
    [17.1371, 17.5279, "Omicron mid"],
    [17.5279, 18.2344, "Omicron mid/high"],
    [18.2344, 18.941, "Omicron high"],
    [18.941, 19.6475, "Pi low"],
    [19.6475, 20.3541, "Pi mid/low"],
    [20.3541, 21.0125, "Pi mid"],
    [21.0125, 21.6229, "Pi mid/high"],
    [21.6229, 22.2332, "Pi high"],
    [22.2332, 22.8436, "Rho low"],
    [22.8436, 23.4539, "Rho mid/low"],
    [23.4539, 24.0643, "Rho mid"],
    [24.0643, 24.6747, "Rho mid/high"],
    [24.6747, 25.285, "Rho high"]
  ];

  // build/mma/ManiaMapAnalyser by Leo_Black/js/estimator/intervals/4k-ln.js
  var ln4K = [
    [4.832, 4.898, "LN 5 mid"],
    [4.898, 4.963, "LN 5 mid/high"],
    [4.963, 5.029, "LN 5 high"],
    [5.029, 5.095, "LN 6 low"],
    [5.095, 5.16, "LN 6 mid/low"],
    [5.16, 5.213, "LN 6 mid"],
    [5.213, 5.264, "LN 6 mid/high"],
    [5.264, 5.314, "LN 6 high"],
    [5.314, 5.446, "LN 7 low"],
    [5.446, 5.521, "LN 7 mid/low"],
    [5.521, 5.577, "LN 7 mid"],
    [5.577, 5.631, "LN 7 mid/high"],
    [5.631, 5.686, "LN 7 high"],
    [5.686, 5.74, "LN 8 low"],
    [5.74, 5.794, "LN 8 mid/low"],
    [5.794, 5.853, "LN 8 mid"],
    [5.853, 5.917, "LN 8 mid/high"],
    [5.917, 5.981, "LN 8 high"],
    [5.981, 6.044, "LN 9 low"],
    [6.044, 6.108, "LN 9 mid/low"],
    [6.108, 6.175, "LN 9 mid"],
    [6.175, 6.246, "LN 9 mid/high"],
    [6.246, 6.318, "LN 9 high"],
    [6.318, 6.389, "LN 10 low"],
    [6.389, 6.461, "LN 10 mid/low"],
    [6.461, 6.534, "LN 10 mid"],
    [6.534, 6.611, "LN 10 mid/high"],
    [6.611, 6.687, "LN 10 high"],
    [6.687, 6.763, "LN 11 low"],
    [6.763, 6.839, "LN 11 mid/low"],
    [6.839, 6.898, "LN 11 mid"],
    [6.898, 6.92, "LN 11 mid/high"],
    [6.92, 6.941, "LN 11 high"],
    [6.941, 7.023, "LN 12 low"],
    [7.023, 7.068, "LN 12 mid/low"],
    [7.068, 7.136, "LN 12 mid"],
    [7.136, 7.225, "LN 12 mid/high"],
    [7.225, 7.313, "LN 12 high"],
    [7.313, 7.401, "LN 13 low"],
    [7.401, 7.49, "LN 13 mid/low"],
    [7.49, 7.578, "LN 13 mid"],
    [7.578, 7.665, "LN 13 mid/high"],
    [7.665, 7.753, "LN 13 high"],
    [7.753, 7.841, "LN 14 low"],
    [7.841, 7.929, "LN 14 mid/low"],
    [7.929, 8.013, "LN 14 mid"],
    [8.013, 8.093, "LN 14 mid/high"],
    [8.093, 8.173, "LN 14 high"],
    [8.173, 8.253, "LN 15 low"],
    [8.253, 8.333, "LN 15 mid/low"],
    [8.333, 8.389, "LN 15 mid"],
    [8.389, 8.428, "LN 15 mid/high"],
    [8.428, 8.47, "LN 15 high"],
    [8.47, 8.509, "Hypersovae LN 16 low"],
    [8.509, 8.548, "Hypersovae LN 16 mid/low"],
    [8.548, 8.586, "Hypersovae LN 16 mid"],
    [8.586, 8.635, "Hypersovae LN 16 mid/high"],
    [8.635, 8.908, "Hypersovae LN 16 high"],
    [8.908, 9.044, "Lnlism LN 17 low"],
    [9.044, 9.18, "Lnlism LN 17 mid/low"],
    [9.18, 9.316, "Lnlism LN 17 mid"],
    [9.316, 9.452, "Lnlism LN 17 mid/high"],
    [9.452, 9.589, "Lnlism LN 17 high"]
  ];

  // build/mma/ManiaMapAnalyser by Leo_Black/js/estimator/intervals/4k-ln-ext.js
  var lnExt4K = [
    [4.832, 4.898, "LN 5 mid"],
    [4.898, 4.963, "LN 5 mid/high"],
    [4.963, 5.095, "LN 5 high"],
    [5.095, 5.143, "LN 6 low"],
    [5.143, 5.16, "LN 6 mid/low"],
    [5.16, 5.213, "LN 6 mid"],
    [5.213, 5.264, "LN 6 mid/high"],
    [5.264, 5.314, "LN 6 high"],
    [5.314, 5.446, "LN 7 low"],
    [5.446, 5.521, "LN 7 mid/low"],
    [5.521, 5.577, "LN 7 mid"],
    [5.577, 5.631, "LN 7 mid/high"],
    [5.631, 5.686, "LN 7 high"],
    [5.686, 5.74, "LN 8 low"],
    [5.74, 5.794, "LN 8 mid/low"],
    [5.794, 5.853, "LN 8 mid"],
    [5.853, 5.917, "LN 8 mid/high"],
    [5.917, 5.981, "LN 8 high"],
    [5.981, 6.044, "LN 9 low"],
    [6.044, 6.108, "LN 9 mid/low"],
    [6.108, 6.175, "LN 9 mid"],
    [6.175, 6.246, "LN 9 mid/high"],
    [6.246, 6.318, "LN 9 high"],
    [6.318, 6.389, "LN 10 low"],
    [6.389, 6.461, "LN 10 mid/low"],
    [6.461, 6.534, "LN 10 mid"],
    [6.534, 6.611, "LN 10 mid/high"],
    [6.611, 6.687, "LN 10 high"],
    [6.687, 6.763, "LN 11 low"],
    [6.763, 6.839, "LN 11 mid/low"],
    [6.839, 6.898, "LN 11 mid"],
    [6.898, 6.92, "LN 11 mid/high"],
    [6.92, 6.941, "LN 11 high"],
    [6.941, 7.023, "LN 12 low"],
    [7.023, 7.068, "LN 12 mid/low"],
    [7.068, 7.136, "LN 12 mid"],
    [7.136, 7.225, "LN 12 mid/high"],
    [7.225, 7.313, "LN 12 high"],
    [7.313, 7.401, "LN 13 low"],
    [7.401, 7.49, "LN 13 mid/low"],
    [7.49, 7.578, "LN 13 mid"],
    [7.578, 7.665, "LN 13 mid/high"],
    [7.665, 7.753, "LN 13 high"],
    [7.753, 7.841, "LN 14 low"],
    [7.841, 7.929, "LN 14 mid/low"],
    [7.929, 8.013, "LN 14 mid"],
    [8.013, 8.093, "LN 14 mid/high"],
    [8.093, 8.173, "LN 14 high"],
    [8.173, 8.253, "LN 15 low"],
    [8.253, 8.333, "LN 15 mid/low"],
    [8.333, 8.389, "LN 15 mid"],
    [8.389, 8.428, "LN 15 mid/high"],
    [8.428, 8.47, "LN 15 high"],
    [8.47, 8.509, "Hypersovae LN 16 low"],
    [8.509, 8.548, "Hypersovae LN 16 mid/low"],
    [8.548, 8.586, "Hypersovae LN 16 mid"],
    [8.586, 8.635, "Hypersovae LN 16 mid/high"],
    [8.635, 8.908, "Hypersovae LN 16 high"],
    [8.908, 9.044, "Lnlism LN 17 low"],
    [9.044, 9.18, "Lnlism LN 17 mid/low"],
    [9.18, 9.2059, "Lnlism LN 17 mid"],
    [9.2059, 9.2546, "Lnlism LN 17 mid/high"],
    [9.2546, 9.3034, "Lnlism LN 17 high"],
    [9.3034, 9.3522, "LN 18 low"],
    [9.3522, 9.401, "LN 18 mid/low"],
    [9.401, 9.486, "LN 18 mid"],
    [9.486, 9.6074, "LN 18 mid/high"],
    [9.6074, 9.7287, "LN 18 high"],
    [9.7287, 9.85, "LN 19 low"],
    [9.85, 9.9713, "LN 19 mid/low"],
    [9.9713, 10.0612, "LN 19 mid"],
    [10.0612, 10.1196, "LN 19 mid/high"],
    [10.1196, 10.178, "LN 19 high"],
    [10.178, 10.2364, "LN 20 low"],
    [10.2364, 10.2949, "LN 20 mid/low"],
    [10.2949, 10.3533, "LN 20 mid"],
    [10.3533, 10.4117, "LN 20 mid/high"],
    [10.4117, 10.4702, "LN 20 high"]
  ];

  // build/mma/ManiaMapAnalyser by Leo_Black/js/estimator/intervals/6k-rc.js
  var rc6K = [
    [3.43, 3.526, "Regular 0 low"],
    [3.526, 3.622, "Regular 0 mid/low"],
    [3.622, 3.718, "Regular 0 mid"],
    [3.718, 3.814, "Regular 0 mid/high"],
    [3.814, 3.91, "Regular 0 high"],
    [3.91, 4.006, "Regular 1 low"],
    [4.006, 4.102, "Regular 1 mid/low"],
    [4.102, 4.21, "Regular 1 mid"],
    [4.21, 4.33, "Regular 1 mid/high"],
    [4.33, 4.45, "Regular 1 high"],
    [4.45, 4.57, "Regular 2 low"],
    [4.57, 4.69, "Regular 2 mid/low"],
    [4.69, 4.831, "Regular 2 mid"],
    [4.831, 4.993, "Regular 2 mid/high"],
    [4.993, 5.155, "Regular 2 high"],
    [5.155, 5.317, "Regular 3 low"],
    [5.317, 5.479, "Regular 3 mid/low"],
    [5.479, 5.59, "Regular 3 mid"],
    [5.59, 5.65, "Regular 3 mid/high"],
    [5.65, 5.71, "Regular 3 high"],
    [5.71, 5.77, "Regular 4 low"],
    [5.77, 5.83, "Regular 4 mid/low"],
    [5.83, 5.919, "Regular 4 mid"],
    [5.919, 6.037, "Regular 4 mid/high"],
    [6.037, 6.155, "Regular 4 high"],
    [6.155, 6.273, "Regular 5 low"],
    [6.273, 6.391, "Regular 5 mid/low"],
    [6.391, 6.49, "Regular 5 mid"],
    [6.49, 6.57, "Regular 5 mid/high"],
    [6.57, 6.65, "Regular 5 high"],
    [6.65, 6.73, "Regular 6 low"],
    [6.73, 6.81, "Regular 6 mid/low"],
    [6.81, 6.873, "Regular 6 mid"],
    [6.873, 6.919, "Regular 6 mid/high"],
    [6.919, 6.965, "Regular 6 high"],
    [6.965, 7.011, "Regular 7 low"],
    [7.011, 7.057, "Regular 7 mid/low"],
    [7.057, 7.119, "Regular 7 mid"],
    [7.119, 7.197, "Regular 7 mid/high"],
    [7.197, 7.275, "Regular 7 high"],
    [7.275, 7.353, "Regular 8 low"],
    [7.353, 7.431, "Regular 8 mid/low"],
    [7.431, 7.503, "Regular 8 mid"],
    [7.503, 7.569, "Regular 8 mid/high"],
    [7.569, 7.635, "Regular 8 high"],
    [7.635, 7.701, "Regular 9 low"],
    [7.701, 7.767, "Regular 9 mid/low"],
    [7.767, 7.833, "Regular 9 mid"],
    [7.833, 7.899, "Regular 9 mid/high"],
    [7.899, 7.965, "Regular 9 high"]
  ];

  // build/mma/ManiaMapAnalyser by Leo_Black/js/estimator/intervals/6k-ln.js
  var ln6K = [
    [3.53, 3.718, "LN 0 low"],
    [3.718, 3.906, "LN 0 mid/low"],
    [3.906, 4.094, "LN 0 mid"],
    [4.094, 4.282, "LN 0 mid/high"],
    [4.282, 4.47, "LN 0 high"],
    [4.47, 4.658, "LN 1 low"],
    [4.658, 4.846, "LN 1 mid/low"],
    [4.846, 4.974, "LN 1 mid"],
    [4.974, 5.042, "LN 1 mid/high"],
    [5.042, 5.11, "LN 1 high"],
    [5.11, 5.178, "LN 2 low"],
    [5.178, 5.246, "LN 2 mid/low"],
    [5.246, 5.294, "LN 2 mid"],
    [5.294, 5.322, "LN 2 mid/high"],
    [5.322, 5.35, "LN 2 high"],
    [5.35, 5.378, "LN 3 low"],
    [5.378, 5.406, "LN 3 mid/low"],
    [5.406, 5.513, "LN 3 mid"],
    [5.513, 5.699, "LN 3 mid/high"],
    [5.699, 5.885, "LN 3 high"],
    [5.885, 6.071, "LN 4 low"],
    [6.071, 6.257, "LN 4 mid/low"],
    [6.257, 6.347, "LN 4 mid"],
    [6.347, 6.341, "LN 4 mid/high"],
    [6.341, 6.335, "LN 4 high"],
    [6.335, 6.329, "LN 5 low"],
    [6.329, 6.323, "LN 5 mid/low"],
    [6.323, 6.371, "LN 5 mid"],
    [6.371, 6.473, "LN 5 mid/high"],
    [6.473, 6.575, "LN 5 high"],
    [6.575, 6.677, "LN 6 low"],
    [6.677, 6.779, "LN 6 mid/low"],
    [6.779, 6.84, "LN 6 mid"],
    [6.84, 6.86, "LN 6 mid/high"],
    [6.86, 6.88, "LN 6 high"],
    [6.88, 6.9, "LN 7 low"],
    [6.9, 6.92, "LN 7 mid/low"],
    [6.92, 6.973, "LN 7 mid"],
    [6.973, 7.059, "LN 7 mid/high"],
    [7.059, 7.145, "LN 7 high"],
    [7.145, 7.231, "LN 8 low"],
    [7.231, 7.317, "LN 8 mid/low"],
    [7.317, 7.366, "LN 8 mid"],
    [7.366, 7.378, "LN 8 mid/high"],
    [7.378, 7.39, "LN 8 high"],
    [7.39, 7.402, "LN 9 low"],
    [7.402, 7.414, "LN 9 mid/low"],
    [7.414, 7.469, "LN 9 mid"],
    [7.469, 7.567, "LN 9 mid/high"],
    [7.567, 7.665, "LN 9 high"],
    [7.665, 7.763, "LN Terra low"],
    [7.763, 7.861, "LN Terra mid/low"],
    [7.861, 7.952, "LN Terra mid"],
    [7.952, 8.036, "LN Terra mid/high"],
    [8.036, 8.12, "LN Terra high"],
    [8.12, 8.204, "LN Celestial low"],
    [8.204, 8.288, "LN Celestial mid/low"],
    [8.288, 8.367, "LN Celestial mid"],
    [8.367, 8.441, "LN Celestial mid/high"],
    [8.441, 8.515, "LN Celestial high"],
    [8.515, 8.589, "LN Mystery low"],
    [8.589, 8.663, "LN Mystery mid/low"],
    [8.663, 8.737, "LN Mystery mid"],
    [8.737, 8.811, "LN Mystery mid/high"],
    [8.811, 8.885, "LN Mystery high"],
    [8.885, 8.959, "LN Nihility low"],
    [8.959, 9.033, "LN Nihility mid/low"],
    [9.033, 9.112, "LN Nihility mid"],
    [9.112, 9.196, "LN Nihility mid/high"],
    [9.196, 9.28, "LN Nihility high"],
    [9.28, 9.364, "LN Finish low"],
    [9.364, 9.448, "LN Finish mid/low"],
    [9.448, 9.532, "LN Finish mid"],
    [9.532, 9.616, "LN Finish mid/high"],
    [9.616, 9.7, "LN Finish high"]
  ];

  // build/mma/ManiaMapAnalyser by Leo_Black/js/estimator/intervals/7k-rc.js
  var rc7K = [
    [3.5085, 3.6631, "Regular 0 low"],
    [3.6631, 3.8177, "Regular 0 mid/low"],
    [3.8177, 3.9723, "Regular 0 mid"],
    [3.9723, 4.1269, "Regular 0 mid/high"],
    [4.1269, 4.2815, "Regular 0 high"],
    [4.2815, 4.4361, "Regular 1 low"],
    [4.4361, 4.5907, "Regular 1 mid/low"],
    [4.5907, 4.7202, "Regular 1 mid"],
    [4.7202, 4.8246, "Regular 1 mid/high"],
    [4.8246, 4.929, "Regular 1 high"],
    [4.929, 5.0334, "Regular 2 low"],
    [5.0334, 5.1378, "Regular 2 mid/low"],
    [5.1378, 5.2379, "Regular 2 mid"],
    [5.2379, 5.3337, "Regular 2 mid/high"],
    [5.3337, 5.4295, "Regular 2 high"],
    [5.4295, 5.5253, "Regular 3 low"],
    [5.5253, 5.6211, "Regular 3 mid/low"],
    [5.6211, 5.6927, "Regular 3 mid"],
    [5.6927, 5.7401, "Regular 3 mid/high"],
    [5.7401, 5.7875, "Regular 3 high"],
    [5.7875, 5.8349, "Regular 4 low"],
    [5.8349, 5.8823, "Regular 4 mid/low"],
    [5.8823, 5.9313, "Regular 4 mid"],
    [5.9313, 5.9819, "Regular 4 mid/high"],
    [5.9819, 6.0325, "Regular 4 high"],
    [6.0325, 6.0831, "Regular 5 low"],
    [6.0831, 6.1337, "Regular 5 mid/low"],
    [6.1337, 6.2176, "Regular 5 mid"],
    [6.2176, 6.3348, "Regular 5 mid/high"],
    [6.3348, 6.452, "Regular 5 high"],
    [6.452, 6.5692, "Regular 6 low"],
    [6.5692, 6.6864, "Regular 6 mid/low"],
    [6.6864, 6.7772, "Regular 6 mid"],
    [6.7772, 6.8416, "Regular 6 mid/high"],
    [6.8416, 6.906, "Regular 6 high"],
    [6.906, 6.9704, "Regular 7 low"],
    [6.9704, 7.0348, "Regular 7 mid/low"],
    [7.0348, 7.1085, "Regular 7 mid"],
    [7.1085, 7.1915, "Regular 7 mid/high"],
    [7.1915, 7.2745, "Regular 7 high"],
    [7.2745, 7.3575, "Regular 8 low"],
    [7.3575, 7.4405, "Regular 8 mid/low"],
    [7.4405, 7.5096, "Regular 8 mid"],
    [7.5096, 7.5648, "Regular 8 mid/high"],
    [7.5648, 7.62, "Regular 8 high"],
    [7.62, 7.6752, "Regular 9 low"],
    [7.6752, 7.7304, "Regular 9 mid/low"],
    [7.7304, 7.8134, "Regular 9 mid"],
    [7.8134, 7.9242, "Regular 9 mid/high"],
    [7.9242, 8.035, "Regular 9 high"],
    [8.035, 8.1458, "Regular 10 low"],
    [8.1458, 8.2566, "Regular 10 mid/low"],
    [8.2566, 8.357, "Regular 10 mid"],
    [8.357, 8.447, "Regular 10 mid/high"],
    [8.447, 8.537, "Regular 10 high"],
    [8.537, 8.627, "Regular Gamma low"],
    [8.627, 8.717, "Regular Gamma mid/low"],
    [8.717, 8.8079, "Regular Gamma mid"],
    [8.8079, 8.8997, "Regular Gamma mid/high"],
    [8.8997, 8.9915, "Regular Gamma high"],
    [8.9915, 9.0833, "Regular Azimuth low"],
    [9.0833, 9.1751, "Regular Azimuth mid/low"],
    [9.1751, 9.2921, "Regular Azimuth mid"],
    [9.2921, 9.4343, "Regular Azimuth mid/high"],
    [9.4343, 9.5765, "Regular Azimuth high"],
    [9.5765, 9.7187, "Regular Zenith low"],
    [9.7187, 9.8609, "Regular Zenith mid/low"],
    [9.8609, 9.9728, "Regular Zenith mid"],
    [9.9728, 10.0544, "Regular Zenith mid/high"],
    [10.0544, 10.136, "Regular Zenith high"],
    [10.136, 10.2176, "Regular Stellium low"],
    [10.2176, 10.2992, "Regular Stellium mid/low"],
    [10.2992, 10.3808, "Regular Stellium mid"],
    [10.3808, 10.4624, "Regular Stellium mid/high"],
    [10.4624, 10.544, "Regular Stellium high"]
  ];

  // build/mma/ManiaMapAnalyser by Leo_Black/js/estimator/intervals/7k-rc-ext.js
  var rcExt7K = [
    [3.5085, 3.6631, "Regular 0 low"],
    [3.6631, 3.8177, "Regular 0 mid/low"],
    [3.8177, 3.9723, "Regular 0 mid"],
    [3.9723, 4.1269, "Regular 0 mid/high"],
    [4.1269, 4.2815, "Regular 0 high"],
    [4.2815, 4.4361, "Regular 1 low"],
    [4.4361, 4.5907, "Regular 1 mid/low"],
    [4.5907, 4.7202, "Regular 1 mid"],
    [4.7202, 4.8246, "Regular 1 mid/high"],
    [4.8246, 4.929, "Regular 1 high"],
    [4.929, 5.0334, "Regular 2 low"],
    [5.0334, 5.1378, "Regular 2 mid/low"],
    [5.1378, 5.2379, "Regular 2 mid"],
    [5.2379, 5.3337, "Regular 2 mid/high"],
    [5.3337, 5.4295, "Regular 2 high"],
    [5.4295, 5.5253, "Regular 3 low"],
    [5.5253, 5.6211, "Regular 3 mid/low"],
    [5.6211, 5.6927, "Regular 3 mid"],
    [5.6927, 5.7401, "Regular 3 mid/high"],
    [5.7401, 5.7875, "Regular 3 high"],
    [5.7875, 5.8349, "Regular 4 low"],
    [5.8349, 5.8823, "Regular 4 mid/low"],
    [5.8823, 5.9313, "Regular 4 mid"],
    [5.9313, 5.9819, "Regular 4 mid/high"],
    [5.9819, 6.0325, "Regular 4 high"],
    [6.0325, 6.0831, "Regular 5 low"],
    [6.0831, 6.1337, "Regular 5 mid/low"],
    [6.1337, 6.2176, "Regular 5 mid"],
    [6.2176, 6.3348, "Regular 5 mid/high"],
    [6.3348, 6.452, "Regular 5 high"],
    [6.452, 6.5692, "Regular 6 low"],
    [6.5692, 6.6864, "Regular 6 mid/low"],
    [6.6864, 6.7772, "Regular 6 mid"],
    [6.7772, 6.8416, "Regular 6 mid/high"],
    [6.8416, 6.906, "Regular 6 high"],
    [6.906, 6.9704, "Regular 7 low"],
    [6.9704, 7.0348, "Regular 7 mid/low"],
    [7.0348, 7.1085, "Regular 7 mid"],
    [7.1085, 7.1915, "Regular 7 mid/high"],
    [7.1915, 7.2745, "Regular 7 high"],
    [7.2745, 7.3575, "Regular 8 low"],
    [7.3575, 7.4405, "Regular 8 mid/low"],
    [7.4405, 7.5096, "Regular 8 mid"],
    [7.5096, 7.5648, "Regular 8 mid/high"],
    [7.5648, 7.62, "Regular 8 high"],
    [7.62, 7.6752, "Regular 9 low"],
    [7.6752, 7.7304, "Regular 9 mid/low"],
    [7.7304, 7.8134, "Regular 9 mid"],
    [7.8134, 7.9242, "Regular 9 mid/high"],
    [7.9242, 8.035, "Regular 9 high"],
    [8.035, 8.1458, "Regular 10 low"],
    [8.1458, 8.2566, "Regular 10 mid/low"],
    [8.2566, 8.357, "Regular 10 mid"],
    [8.357, 8.447, "Regular 10 mid/high"],
    [8.447, 8.537, "Regular 10 high"],
    [8.537, 8.627, "Regular Gamma low"],
    [8.627, 8.717, "Regular Gamma mid/low"],
    [8.717, 8.8079, "Regular Gamma mid"],
    [8.8079, 8.8997, "Regular Gamma mid/high"],
    [8.8997, 8.9915, "Regular Gamma high"],
    [8.9915, 9.0833, "Regular Azimuth low"],
    [9.0833, 9.1751, "Regular Azimuth mid/low"],
    [9.1751, 9.2921, "Regular Azimuth mid"],
    [9.2921, 9.4343, "Regular Azimuth mid/high"],
    [9.4343, 9.5765, "Regular Azimuth high"],
    [9.5765, 9.7187, "Regular Zenith low"],
    [9.7187, 9.8609, "Regular Zenith mid/low"],
    [9.8609, 9.9728, "Regular Zenith mid"],
    [9.9728, 10.0544, "Regular Zenith mid/high"],
    [10.0544, 10.136, "Regular Zenith high"],
    [10.136, 10.2468, "Regular Stellium low"],
    [10.2468, 10.3102, "Regular Stellium mid/low"],
    [10.3102, 10.3737, "Regular Stellium mid"],
    [10.3737, 10.4371, "Regular Stellium mid/high"],
    [10.4371, 10.5006, "Regular Stellium high"],
    [10.5006, 10.564, "Wild 8 low"],
    [10.564, 10.6274, "Wild 8 mid/low"],
    [10.6274, 10.6907, "Wild 8 mid"],
    [10.6907, 10.7539, "Wild 8 mid/high"],
    [10.7539, 10.8171, "Wild 8 high"],
    [10.8171, 10.8803, "Wild 9 low"],
    [10.8803, 10.9435, "Wild 9 mid/low"],
    [10.9435, 11.0067, "Wild 9 mid"],
    [11.0067, 11.0699, "Wild 9 mid/high"],
    [11.0699, 11.1331, "Wild 9 high"]
  ];

  // build/mma/ManiaMapAnalyser by Leo_Black/js/estimator/intervals/7k-ln.js
  var ln7K = [
    [4.836, 4.9704, "LN 3 low"],
    [4.9704, 5.1048, "LN 3 mid/low"],
    [5.1048, 5.2392, "LN 3 mid"],
    [5.2392, 5.3736, "LN 3 mid/high"],
    [5.3736, 5.508, "LN 3 high"],
    [5.508, 5.5592, "LN 4 low"],
    [5.5592, 5.6104, "LN 4 mid/low"],
    [5.6104, 5.6616, "LN 4 mid"],
    [5.6616, 5.7128, "LN 4 mid/high"],
    [5.7128, 5.764, "LN 4 high"],
    [5.764, 5.8824, "LN 5 low"],
    [5.8824, 6.0008, "LN 5 mid/low"],
    [6.0008, 6.1192, "LN 5 mid"],
    [6.1192, 6.2376, "LN 5 mid/high"],
    [6.2376, 6.356, "LN 5 high"],
    [6.356, 6.4708, "LN 6 low"],
    [6.4708, 6.5856, "LN 6 mid/low"],
    [6.5856, 6.7004, "LN 6 mid"],
    [6.7004, 6.8152, "LN 6 mid/high"],
    [6.8152, 6.93, "LN 6 high"],
    [6.93, 6.9372, "LN 7 low"],
    [6.9372, 6.9444, "LN 7 mid/low"],
    [6.9444, 6.9516, "LN 7 mid"],
    [6.9516, 6.9588, "LN 7 mid/high"],
    [6.9588, 7.053, "LN 7 high"],
    [7.053, 7.1472, "LN 8 low"],
    [7.1472, 7.2414, "LN 8 mid/low"],
    [7.2414, 7.3356, "LN 8 mid"],
    [7.3356, 7.4298, "LN 8 mid/high"],
    [7.4298, 7.4872, "LN 8 high"],
    [7.4872, 7.5446, "LN 9 low"],
    [7.5446, 7.602, "LN 9 mid/low"],
    [7.602, 7.6594, "LN 9 mid"],
    [7.6594, 7.7168, "LN 9 mid/high"],
    [7.7168, 7.8572, "LN 9 high"],
    [7.8572, 7.9976, "LN 10 low"],
    [7.9976, 8.138, "LN 10 mid/low"],
    [8.138, 8.2784, "LN 10 mid"],
    [8.2784, 8.4188, "LN 10 mid/high"],
    [8.4188, 8.4938, "LN 10 high"],
    [8.4938, 8.5688, "LN Gamma low"],
    [8.5688, 8.6438, "LN Gamma mid/low"],
    [8.6438, 8.7188, "LN Gamma mid"],
    [8.7188, 8.7938, "LN Gamma mid/high"],
    [8.7938, 8.8878, "LN Gamma high"],
    [8.8878, 8.9818, "LN Azimuth low"],
    [8.9818, 9.0758, "LN Azimuth mid/low"],
    [9.0758, 9.1698, "LN Azimuth mid"],
    [9.1698, 9.2638, "LN Azimuth mid/high"],
    [9.2638, 9.3784, "LN Azimuth high"],
    [9.3784, 9.493, "LN Zenith low"],
    [9.493, 9.6076, "LN Zenith mid/low"],
    [9.6076, 9.7222, "LN Zenith mid"],
    [9.7222, 9.8368, "LN Zenith mid/high"],
    [9.8368, 9.975, "LN Zenith high"],
    [9.975, 10.1132, "LN Stellium low"],
    [10.1132, 10.2514, "LN Stellium mid/low"],
    [10.2514, 10.3896, "LN Stellium mid"],
    [10.3896, 10.5278, "LN Stellium mid/high"],
    [10.5278, 10.666, "LN Stellium high"]
  ];

  // build/mma/ManiaMapAnalyser by Leo_Black/js/estimator/intervals/10k-rc.js
  var rc10K = [
    [1.5427, 1.6496, "Level 0 low"],
    [1.6496, 1.7565, "Level 0 mid/low"],
    [1.7565, 1.8635, "Level 0 mid"],
    [1.8635, 1.9704, "Level 0 mid/high"],
    [1.9704, 2.0773, "Level 0 high"],
    [2.0773, 2.1842, "Level 1 low"],
    [2.1842, 2.2911, "Level 1 mid/low"],
    [2.2911, 2.3889, "Level 1 mid"],
    [2.3889, 2.4778, "Level 1 mid/high"],
    [2.4778, 2.5666, "Level 1 high"],
    [2.5666, 2.6554, "Level 2 low"],
    [2.6554, 2.7443, "Level 2 mid/low"],
    [2.7443, 2.8622, "Level 2 mid"],
    [2.8622, 3.0092, "Level 2 mid/high"],
    [3.0092, 3.1563, "Level 2 high"],
    [3.1563, 3.3033, "Level 3 low"],
    [3.3033, 3.4503, "Level 3 mid/low"],
    [3.4503, 3.5455, "Level 3 mid"],
    [3.5455, 3.5887, "Level 3 mid/high"],
    [3.5887, 3.632, "Level 3 high"],
    [3.632, 3.6752, "Level 4 low"],
    [3.6752, 3.7184, "Level 4 mid/low"],
    [3.7184, 3.7864, "Level 4 mid"],
    [3.7864, 3.879, "Level 4 mid/high"],
    [3.879, 3.9717, "Level 4 high"],
    [3.9717, 4.0643, "Level 5 low"],
    [4.0643, 4.157, "Level 5 mid/low"],
    [4.157, 4.2547, "Level 5 mid"],
    [4.2547, 4.3575, "Level 5 mid/high"],
    [4.3575, 4.4602, "Level 5 high"],
    [4.4602, 4.563, "Level 6 low"],
    [4.563, 4.6658, "Level 6 mid/low"],
    [4.6658, 4.7767, "Level 6 mid"],
    [4.7767, 4.8956, "Level 6 mid/high"],
    [4.8956, 5.0146, "Level 6 high"],
    [5.0146, 5.1335, "Level 7 low"],
    [5.1335, 5.2525, "Level 7 mid/low"],
    [5.2525, 5.3615, "Level 7 mid"],
    [5.3615, 5.4607, "Level 7 mid/high"],
    [5.4607, 5.5598, "Level 7 high"],
    [5.5598, 5.659, "Level 8 low"],
    [5.659, 5.7581, "Level 8 mid/low"],
    [5.7581, 5.8642, "Level 8 mid"],
    [5.8642, 5.9773, "Level 8 mid/high"],
    [5.9773, 6.0904, "Level 8 high"],
    [6.0904, 6.2034, "Level 9 low"],
    [6.2034, 6.3165, "Level 9 mid/low"],
    [6.3165, 6.4809, "Level 9 mid"],
    [6.4809, 6.6967, "Level 9 mid/high"],
    [6.6967, 6.9125, "Level 9 high"],
    [6.9125, 7.1283, "Level 10 low"],
    [7.1283, 7.3441, "Level 10 mid/low"],
    [7.3441, 7.4888, "Level 10 mid"],
    [7.4888, 7.5624, "Level 10 mid/high"],
    [7.5624, 7.6361, "Level 10 high"],
    [7.6361, 7.7097, "Level XI low"],
    [7.7097, 7.7834, "Level XI mid/low"],
    [7.7834, 7.8989, "Level XI mid"],
    [7.8989, 8.0564, "Level XI mid/high"],
    [8.0564, 8.2139, "Level XI high"],
    [8.2139, 8.3714, "Level V low"],
    [8.3714, 8.5289, "Level V mid/low"],
    [8.5289, 8.6864, "Level V mid"],
    [8.6864, 8.8439, "Level V mid/high"],
    [8.8439, 9.0014, "Level V high"]
  ];

  // build/mma/ManiaMapAnalyser by Leo_Black/js/estimator/intervals/index.js
  var DAN_INDEX = {
    4: {
      RC: { default: rc4K, extended: rcExt4K },
      LN: { default: ln4K, extended: lnExt4K }
    },
    6: {
      RC: { default: rc6K },
      LN: { default: ln6K }
    },
    7: {
      RC: { default: rc7K, extended: rcExt7K },
      LN: { default: ln7K }
    },
    10: {
      RC: { default: rc10K }
    }
  };

  // build/mma/ManiaMapAnalyser by Leo_Black/js/estimator/reworkEstimatorUtils.js
  var DAN_MEANS = [
    [6.562, "Alpha"],
    [6.957, "Beta"],
    [7.459, "Gamma"],
    [7.939, "Delta"],
    [9.095, "Epsilon"],
    [9.473, "Emik Zeta"],
    [10.162, "Thaumiel Eta"],
    [10.782, "CloverWisp Theta"]
  ];
  var DAN_ORDER_START = 11;
  function precomputeDanBoundaries() {
    const means = DAN_MEANS.map(([mean]) => mean);
    const boundaries = [];
    for (let i = 0; i < DAN_MEANS.length; i += 1) {
      const mean = means[i];
      const lower = i > 0 ? (means[i - 1] + mean) / 2 : mean - ((means[1] + mean) / 2 - mean);
      const upper = i < means.length - 1 ? (mean + means[i + 1]) / 2 : mean + (mean - means[i - 1]) / 2;
      boundaries.push([lower, upper]);
    }
    return boundaries;
  }
  var DAN_BOUNDARIES = precomputeDanBoundaries();
  function estimateDanielDan(sr) {
    if (!Number.isFinite(sr)) {
      return {
        label: "Unknown",
        numeric: null
      };
    }
    if (sr < DAN_BOUNDARIES[0][0]) {
      return {
        label: `< ${DAN_MEANS[0][1]} Low`,
        numeric: null
      };
    }
    if (sr >= DAN_BOUNDARIES[DAN_BOUNDARIES.length - 1][1]) {
      return {
        label: `> ${DAN_MEANS[DAN_MEANS.length - 1][1]} High`,
        numeric: null
      };
    }
    for (let i = 0; i < DAN_MEANS.length; i += 1) {
      const [lower, upper] = DAN_BOUNDARIES[i];
      if (sr >= lower && sr < upper) {
        const tRaw = (sr - lower) / (upper - lower);
        const t = Math.max(0, Math.min(tRaw, 1));
        const numeric = Number((DAN_ORDER_START + i + t).toFixed(2));
        let label;
        if (t < 1 / 3) {
          label = `${DAN_MEANS[i][1]} Low`;
        } else if (t < 2 / 3) {
          label = `${DAN_MEANS[i][1]} Mid`;
        } else {
          label = `${DAN_MEANS[i][1]} High`;
        }
        return {
          label,
          numeric
        };
      }
    }
    return {
      label: "Unknown",
      numeric: null
    };
  }
  function intervalLookup(sr, table, fallbackLabel) {
    for (const [lower, upper, name] of table) {
      if (lower <= sr && sr <= upper) return name;
    }
    if (sr < table[0][0]) return `< ${table[0][2]}`;
    if (sr > table[table.length - 1][1]) return `> ${table[table.length - 1][2]}`;
    return fallbackLabel;
  }
  function estDiff(sr, lnRatio, columnCount2, useExtended = false, enableAlwaysShowLNDifficulty = false) {
    const keys = DAN_INDEX[columnCount2];
    if (!keys) return "Unknown difficulty";
    const rcTable = keys.RC[useExtended ? "extended" : "default"] ?? keys.RC.default;
    const rcDiff = intervalLookup(sr, rcTable, "Unknown RC difficulty");
    if (lnRatio < 0.15 && !enableAlwaysShowLNDifficulty) return rcDiff;
    const lnTable = keys.LN?.[useExtended ? "extended" : "default"] ?? keys.LN?.default;
    if (!lnTable) return rcDiff;
    const lnDiff = intervalLookup(sr, lnTable, "Unknown LN difficulty");
    return `${rcDiff} || ${lnDiff}`;
  }
  function estDiff2(sr, srLN, columnCount2, useExtended = false) {
    const keys = DAN_INDEX[columnCount2];
    if (!keys) return "Unknown difficulty";
    const rcTable = keys.RC[useExtended ? "extended" : "default"] ?? keys.RC.default;
    const rcDiff = intervalLookup(sr, rcTable, "Unknown RC difficulty");
    if (srLN <= 0) return rcDiff;
    const lnTable = keys.LN?.[useExtended ? "extended" : "default"] ?? keys.LN?.default;
    if (!lnTable) return rcDiff;
    const lnDiff = intervalLookup(srLN, lnTable, "Unknown LN difficulty");
    return `${rcDiff} || ${lnDiff}`;
  }
  function normalizeReworkResult(result) {
    if (typeof result === "number") {
      if (result === -1) {
        throw new Error("Beatmap parse failed");
      }
      if (result === -2) {
        throw new Error("Beatmap mode is not mania");
      }
      throw new Error(`Unknown result code: ${result}`);
    }
    let sr;
    let lnRatio;
    let columnCount2;
    let graph = null;
    if (Array.isArray(result)) {
      [sr, lnRatio, columnCount2] = result;
    } else if (result && typeof result === "object") {
      sr = Number(result.star);
      lnRatio = Number(result.lnRatio);
      columnCount2 = Number(result.columnCount);
      graph = result.graph && typeof result.graph === "object" ? result.graph : null;
    } else {
      throw new Error("Unexpected calculation result format");
    }
    if (!Number.isFinite(sr) || !Number.isFinite(lnRatio) || !Number.isFinite(columnCount2)) {
      throw new Error("Invalid estimator output" + sr + lnRatio + columnCount2);
    }
    return {
      star: sr,
      lnRatio,
      columnCount: columnCount2,
      graph
    };
  }

  // build/mma/ManiaMapAnalyser by Leo_Black/js/estimator/sunnyEstimator.js
  function runSunnyEstimatorFromText(osuText, options = {}, parsed = null) {
    const speedRate = options.speedRate ?? 1;
    const odFlag = options.odFlag ?? null;
    const cvtFlag = options.cvtFlag ?? null;
    const withGraph = options.withGraph === true;
    const rawResult = calculate(osuText, speedRate, odFlag, cvtFlag, { withGraph, classicMod: options.classicMod === true, withPpMetrics: options.withPpMetrics === true }, parsed);
    const parsedResult = normalizeReworkResult(rawResult);
    return {
      ...parsedResult,
      ...rawResult && rawResult.ppMetrics ? { ppMetrics: rawResult.ppMetrics } : {},
      estDiff: estDiff(parsedResult.star, parsedResult.lnRatio, parsedResult.columnCount, options.extendedEstimationRange === true, options.enableAlwaysShowLNDifficulty === true),
      numericDifficulty: null,
      numericDifficultyHint: null
    };
  }

  // build/mma/ManiaMapAnalyser by Leo_Black/js/rework/danielAlgorithm.js
  function preprocessDaniel(osuText, speedRate, _odFlag, parsed = null) {
    const parser = parsed ?? new OsuFileParser(osuText);
    if (!parsed) parser.process();
    const parsedData = parser.getParsedData();
    const lnRatio = Number(parsedData.lnRatio) || 0;
    const columnCount2 = Number(parsedData.columnCount) || 0;
    if (parsedData.status === "Fail") {
      return {
        status: "Fail",
        x: 0,
        K: 0,
        T: 0,
        noteSeq: [],
        noteSeqByColumn: [],
        lnRatio,
        columnCount: columnCount2
      };
    }
    if (parsedData.status === "NotMania") {
      return {
        status: "NotMania",
        x: 0,
        K: 0,
        T: 0,
        noteSeq: [],
        noteSeqByColumn: [],
        lnRatio,
        columnCount: columnCount2
      };
    }
    if (columnCount2 !== 4) {
      return {
        status: "UnsupportedKeys",
        x: 0,
        K: columnCount2,
        T: 0,
        noteSeq: [],
        noteSeqByColumn: [],
        lnRatio,
        columnCount: columnCount2
      };
    }
    const od = 9;
    const timeScale = speedRate !== 0 ? 1 / speedRate : 1;
    const noteSeq = [];
    for (let i = 0; i < parsedData.columns.length; i += 1) {
      const k = parsedData.columns[i];
      let h = parsedData.noteStarts[i];
      h = Math.floor(h * timeScale);
      noteSeq.push([k, h]);
    }
    noteSeq.sort((a, b) => {
      if (a[1] !== b[1]) return a[1] - b[1];
      return a[0] - b[0];
    });
    const K = columnCount2;
    const noteSeqByColumn = Array.from({ length: K }, () => []);
    for (const n of noteSeq) {
      const col = n[0];
      if (col >= 0 && col < K) noteSeqByColumn[col].push(n);
    }
    let x = 0.3 * Math.sqrt((64.5 - Math.ceil(od * 3)) / 500);
    x = Math.min(x, 0.6 * (x - 0.09) + 0.09);
    const T = noteSeq.length ? noteSeq[noteSeq.length - 1][1] + 1 : 0;
    return {
      status: "OK",
      x,
      K,
      T,
      noteSeq,
      noteSeqByColumn,
      lnRatio,
      columnCount: columnCount2
    };
  }
  function getCorners2(T, noteSeq) {
    const cornersBase = /* @__PURE__ */ new Set();
    for (const [, h] of noteSeq) {
      cornersBase.add(h);
      cornersBase.add(h + 501);
      cornersBase.add(h - 499);
      cornersBase.add(h + 1);
    }
    cornersBase.add(0);
    cornersBase.add(T);
    const baseCorners = [...cornersBase].filter((s) => s >= 0 && s <= T).sort((a, b) => a - b);
    const cornersA = /* @__PURE__ */ new Set();
    for (const [, h] of noteSeq) {
      cornersA.add(h);
      cornersA.add(h + 1e3);
      cornersA.add(h - 1e3);
    }
    cornersA.add(0);
    cornersA.add(T);
    const ACorners = [...cornersA].filter((s) => s >= 0 && s <= T).sort((a, b) => a - b);
    const allCorners = [.../* @__PURE__ */ new Set([...baseCorners, ...ACorners])].sort((a, b) => a - b);
    return { allCorners, baseCorners, ACorners };
  }
  function getKeyUsage2(K, T, noteSeq, baseCorners) {
    const keyUsage = {};
    for (let k = 0; k < K; k += 1) {
      keyUsage[k] = new Uint8Array(baseCorners.length);
    }
    for (const [k, h] of noteSeq) {
      const startTime = Math.max(h - 150, 0);
      const endTime = Math.min(h + 150, T - 1);
      const leftIdx = bisectLeft(baseCorners, startTime);
      const rightIdx = bisectLeft(baseCorners, endTime);
      for (let idx = leftIdx; idx < rightIdx; idx += 1) {
        keyUsage[k][idx] = 1;
      }
    }
    return keyUsage;
  }
  function getKeyUsage4002(K, noteSeq, baseCorners) {
    const keyUsage400 = {};
    for (let k = 0; k < K; k += 1) {
      keyUsage400[k] = new Float64Array(baseCorners.length);
    }
    const k400Scale = 3.75 / 400 ** 2;
    for (const [k, h] of noteSeq) {
      const left400Idx = bisectLeft(baseCorners, h - 400);
      const centerIdx = bisectLeft(baseCorners, h);
      const right400Idx = bisectLeft(baseCorners, h + 400);
      if (centerIdx >= 0 && centerIdx < baseCorners.length) {
        keyUsage400[k][centerIdx] += 3.75;
      }
      for (let idx = left400Idx; idx < centerIdx; idx += 1) {
        keyUsage400[k][idx] += 3.75 - k400Scale * (baseCorners[idx] - h) ** 2;
      }
      for (let idx = centerIdx + 1; idx < right400Idx; idx += 1) {
        keyUsage400[k][idx] += 3.75 - k400Scale * (baseCorners[idx] - h) ** 2;
      }
    }
    return keyUsage400;
  }
  function computeAnchor2(K, keyUsage400, baseCorners) {
    const anchor = new Float64Array(baseCorners.length);
    for (let idx = 0; idx < baseCorners.length; idx += 1) {
      const counts = new Array(K).fill(0).map((_, k) => keyUsage400[k][idx]);
      counts.sort((a, b) => b - a);
      const nonZero = counts.filter((v) => v > 0);
      let raw = 0;
      if (nonZero.length > 1) {
        let walk = 0;
        let maxWalk = 0;
        for (let i = 0; i < nonZero.length - 1; i += 1) {
          const ratio = nonZero[i + 1] / nonZero[i];
          const weight = 1 - 4 * (0.5 - ratio) ** 2;
          walk += nonZero[i] * weight;
          maxWalk += nonZero[i];
        }
        raw = maxWalk > 0 ? walk / maxWalk : 0;
      }
      anchor[idx] = 1 + Math.min(raw - 0.18, 5 * (raw - 0.22) ** 3);
    }
    return anchor;
  }
  function computeJbar2(K, x, noteSeqByColumn, baseCorners) {
    const xPowQuarter = 0.11 * x ** 0.25;
    const Jks = {};
    const deltaKs = {};
    for (let k = 0; k < K; k += 1) {
      Jks[k] = new Float64Array(baseCorners.length);
      deltaKs[k] = new Float64Array(baseCorners.length).fill(1e9);
    }
    for (let k = 0; k < K; k += 1) {
      const notes = noteSeqByColumn[k] || [];
      for (let i = 0; i < notes.length - 1; i += 1) {
        const start = notes[i][1];
        const end = notes[i + 1][1];
        if (end <= start) continue;
        const leftIdx = bisectLeft(baseCorners, start);
        const rightIdx = bisectLeft(baseCorners, end);
        if (leftIdx >= rightIdx) continue;
        const delta = 1e-3 * (end - start);
        const val = delta ** -1 * (delta + xPowQuarter) ** -1 * jackNerfer(delta);
        for (let idx = leftIdx; idx < rightIdx; idx += 1) {
          Jks[k][idx] = val;
          deltaKs[k][idx] = delta;
        }
      }
    }
    const JbarKs = {};
    for (let k = 0; k < K; k += 1) {
      JbarKs[k] = smoothOnCorners(baseCorners, Jks[k], 500, 1e-3, "sum");
    }
    const Jbar = new Float64Array(baseCorners.length);
    for (let i = 0; i < baseCorners.length; i += 1) {
      let num = 0;
      let den = 0;
      for (let k = 0; k < K; k += 1) {
        const v = JbarKs[k][i];
        const w = 1 / Math.max(deltaKs[k][i], 1e-9);
        num += Math.max(v, 0) ** 5 * w;
        den += w;
      }
      Jbar[i] = (num / Math.max(den, 1e-9)) ** 0.2;
    }
    return { deltaKs, Jbar };
  }
  function computeXbar2(K, x, noteSeqByColumn, activeColumns, baseCorners) {
    const crossMatrix2 = [
      [-1],
      [0.075, 0.075],
      [0.125, 0.05, 0.125],
      [0.125, 0.125, 0.125, 0.125],
      [0.175, 0.25, 0.05, 0.25, 0.175],
      [0.175, 0.25, 0.175, 0.175, 0.25, 0.175],
      [0.225, 0.35, 0.25, 0.05, 0.25, 0.35, 0.225],
      [0.225, 0.35, 0.25, 0.225, 0.225, 0.25, 0.35, 0.225],
      [0.275, 0.45, 0.35, 0.25, 0.05, 0.25, 0.35, 0.45, 0.275],
      [0.275, 0.45, 0.35, 0.25, 0.275, 0.275, 0.25, 0.35, 0.45, 0.275],
      [0.325, 0.55, 0.45, 0.35, 0.25, 0.05, 0.25, 0.35, 0.45, 0.55, 0.325]
    ];
    const crossCoeff = crossMatrix2[K] || new Array(K + 1).fill(1 / (K + 1));
    const Xks = {};
    const fastCross = {};
    for (let k = 0; k < K + 1; k += 1) {
      Xks[k] = new Float64Array(baseCorners.length);
      fastCross[k] = new Float64Array(baseCorners.length);
    }
    for (let k = 0; k < K + 1; k += 1) {
      let notesInPair = [];
      if (k === 0) {
        notesInPair = noteSeqByColumn[0] || [];
      } else if (k === K) {
        notesInPair = noteSeqByColumn[K - 1] || [];
      } else {
        notesInPair = mergeByHead(noteSeqByColumn[k - 1] || [], noteSeqByColumn[k] || []);
      }
      for (let i = 1; i < notesInPair.length; i += 1) {
        const start = notesInPair[i - 1][1];
        const end = notesInPair[i][1];
        if (end <= start) continue;
        const leftIdx = bisectLeft(baseCorners, start);
        const rightIdx = bisectLeft(baseCorners, end);
        if (rightIdx <= leftIdx) continue;
        const delta = 1e-3 * (end - start);
        let val = 0.16 * Math.max(x, delta) ** -2;
        const leftCols = activeColumns[leftIdx] || [];
        const rightCols = activeColumns[rightIdx] || [];
        const leftInactive = !leftCols.includes(k - 1) && !rightCols.includes(k - 1);
        const rightInactive = !leftCols.includes(k) && !rightCols.includes(k);
        if (leftInactive || rightInactive) {
          val *= 1 - (crossCoeff[k] ?? 0);
        }
        const fastVal = Math.max(0, 0.4 * Math.max(delta, 0.06, 0.75 * x) ** -2 - 80);
        for (let idx = leftIdx; idx < rightIdx; idx += 1) {
          Xks[k][idx] = val;
          fastCross[k][idx] = fastVal;
        }
      }
    }
    const XBase = new Float64Array(baseCorners.length);
    for (let i = 0; i < baseCorners.length; i += 1) {
      let sum1 = 0;
      let sum2 = 0;
      for (let k = 0; k < K + 1; k += 1) {
        sum1 += Xks[k][i] * (crossCoeff[k] ?? 0);
      }
      for (let k = 0; k < K; k += 1) {
        const pair = fastCross[k][i] * (crossCoeff[k] ?? 0) * fastCross[k + 1][i] * (crossCoeff[k + 1] ?? 0);
        if (pair > 0) {
          sum2 += Math.sqrt(pair);
        }
      }
      XBase[i] = sum1 + sum2;
    }
    return smoothOnCorners(baseCorners, XBase, 500, 1e-3, "sum");
  }
  function computePbar2(x, noteSeq, anchor, baseCorners) {
    const streamBooster = (delta) => {
      const bpm = Math.max(0, Math.min(7.5 / Math.max(delta, 1e-9), 420));
      const primary = 0.1 / (1 + Math.exp(-0.06 * (bpm - 175)));
      const secondary = bpm >= 200 && bpm <= 350 ? 0.3 * (1 - Math.exp(-0.02 * (bpm - 200))) : 0;
      return 1 + primary + secondary;
    };
    const PStep = new Float64Array(baseCorners.length);
    const xInv = x ** -1;
    const xSixth = x / 6;
    const xHalf = x / 2;
    const twoThirdsX = 2 * x / 3;
    const baseInc = (0.08 * xInv * (1 - 24 * xInv * xSixth ** 2)) ** 0.25;
    const spike = 1e3 * (0.02 * (4 / x - 24)) ** 0.25;
    for (let i = 0; i < noteSeq.length - 1; i += 1) {
      const hL = noteSeq[i][1];
      const hR = noteSeq[i + 1][1];
      const deltaTime = hR - hL;
      if (deltaTime < 1e-9) {
        const leftIdx2 = bisectLeft(baseCorners, hL);
        const rightIdx2 = bisectRight2(baseCorners, hL);
        for (let idx = leftIdx2; idx < rightIdx2; idx += 1) {
          PStep[idx] += spike;
        }
        continue;
      }
      const leftIdx = bisectLeft(baseCorners, hL);
      const rightIdx = bisectLeft(baseCorners, hR);
      if (rightIdx <= leftIdx) continue;
      const delta = 1e-3 * deltaTime;
      const bVal = streamBooster(delta);
      let inc;
      if (delta < twoThirdsX) {
        inc = delta ** -1 * (0.08 * xInv * (1 - 24 * xInv * (delta - xHalf) ** 2)) ** 0.25 * Math.max(bVal, 1);
      } else {
        inc = delta ** -1 * baseInc * Math.max(bVal, 1);
      }
      for (let idx = leftIdx; idx < rightIdx; idx += 1) {
        const boosted = inc * anchor[idx];
        PStep[idx] += Math.min(boosted, Math.max(inc, inc * 2 - 10));
      }
    }
    return smoothOnCorners(baseCorners, PStep, 500, 1e-3, "sum");
  }
  function computeAbar2(K, activeColumns, deltaKs, ACorners, baseCorners) {
    const dks = {};
    for (let k = 0; k < K - 1; k += 1) {
      dks[k] = new Float64Array(baseCorners.length);
    }
    for (let i = 0; i < baseCorners.length; i += 1) {
      const cols = activeColumns[i] || [];
      for (let j = 0; j < cols.length - 1; j += 1) {
        const k0 = cols[j];
        const k1 = cols[j + 1];
        dks[k0][i] = Math.abs(deltaKs[k0][i] - deltaKs[k1][i]) + 0.4 * Math.max(0, Math.max(deltaKs[k0][i], deltaKs[k1][i]) - 0.11);
      }
    }
    const AStep = new Float64Array(ACorners.length).fill(1);
    for (let i = 0; i < ACorners.length; i += 1) {
      let idx = bisectLeft(baseCorners, ACorners[i]);
      idx = Math.max(0, Math.min(idx, baseCorners.length - 1));
      const cols = activeColumns[idx] || [];
      for (let j = 0; j < cols.length - 1; j += 1) {
        const k0 = cols[j];
        const k1 = cols[j + 1];
        const dVal = dks[k0][idx];
        const dk0 = deltaKs[k0][idx];
        const dk1 = deltaKs[k1][idx];
        if (dVal < 0.02) {
          AStep[i] *= Math.min(0.75 + 0.5 * Math.max(dk0, dk1), 1);
        } else if (dVal < 0.07) {
          AStep[i] *= Math.min(0.65 + 5 * dVal + 0.5 * Math.max(dk0, dk1), 1);
        }
      }
    }
    return smoothOnCorners(ACorners, AStep, 250, 1, "avg");
  }
  function calculateDaniel(osuText, speedRate = 1, odFlag = null, options = {}, parsed = null) {
    const withGraph = options?.withGraph === true;
    const {
      status,
      x,
      K,
      T,
      noteSeq,
      noteSeqByColumn,
      lnRatio,
      columnCount: columnCount2
    } = preprocessDaniel(osuText, speedRate, odFlag, parsed);
    if (status === "Fail") return -1;
    if (status === "NotMania") return -2;
    if (status === "UnsupportedKeys") return -3;
    if (!noteSeq.length || K <= 0 || T <= 0) return -1;
    const { allCorners, baseCorners, ACorners } = getCorners2(T, noteSeq);
    const keyUsage = getKeyUsage2(K, T, noteSeq, baseCorners);
    const activeColumns = baseCorners.map((_, i) => {
      const active = [];
      for (let k = 0; k < K; k += 1) {
        if (keyUsage[k][i]) active.push(k);
      }
      return active;
    });
    const keyUsage400 = getKeyUsage4002(K, noteSeq, baseCorners);
    const anchor = computeAnchor2(K, keyUsage400, baseCorners);
    const { deltaKs, Jbar: JbarBase } = computeJbar2(K, x, noteSeqByColumn, baseCorners);
    const Jbar = interpValues(allCorners, baseCorners, JbarBase);
    const XbarBase = computeXbar2(K, x, noteSeqByColumn, activeColumns, baseCorners);
    const Xbar = interpValues(allCorners, baseCorners, XbarBase);
    const PbarBase = computePbar2(x, noteSeq, anchor, baseCorners);
    const Pbar = interpValues(allCorners, baseCorners, PbarBase);
    const AbarBase = computeAbar2(K, activeColumns, deltaKs, ACorners, baseCorners);
    const Abar = interpValues(allCorners, ACorners, AbarBase);
    const { CStep, KsStep } = computeCAndKs(K, noteSeq, keyUsage, baseCorners);
    const CArr = stepInterp(allCorners, baseCorners, CStep);
    const KsArr = stepInterp(allCorners, baseCorners, KsStep);
    const DAll = new Array(allCorners.length).fill(0);
    for (let i = 0; i < allCorners.length; i += 1) {
      const leftPart = 0.4 * (Abar[i] ** (3 / KsArr[i]) * Math.min(Jbar[i], 8 + 0.85 * Jbar[i])) ** 1.5;
      const rightPart = 0.6 * (Abar[i] ** (2 / 3) * (0.8 * Pbar[i])) ** 1.5;
      const SAll = (leftPart + rightPart) ** (2 / 3);
      const TAll = Abar[i] ** (3 / KsArr[i]) * Xbar[i] / (Xbar[i] + SAll + 1);
      DAll[i] = 2.7 * SAll ** 0.5 * TAll ** 1.5 + SAll * 0.27;
    }
    const gaps = new Array(allCorners.length).fill(0);
    gaps[0] = (allCorners[1] - allCorners[0]) / 2;
    gaps[gaps.length - 1] = (allCorners[allCorners.length - 1] - allCorners[allCorners.length - 2]) / 2;
    for (let i = 1; i < allCorners.length - 1; i += 1) {
      gaps[i] = (allCorners[i + 1] - allCorners[i - 1]) / 2;
    }
    const effectiveWeights = CArr.map((c, i) => c * gaps[i]);
    const sortedIndices = DAll.map((_, i) => i).sort((a, b) => DAll[a] - DAll[b]);
    const DSorted = sortedIndices.map((i) => DAll[i]);
    const wSorted = sortedIndices.map((i) => effectiveWeights[i]);
    const cumWeights = new Array(wSorted.length).fill(0);
    let running = 0;
    for (let i = 0; i < wSorted.length; i += 1) {
      running += wSorted[i];
      cumWeights[i] = running;
    }
    const totalWeight = cumWeights[cumWeights.length - 1];
    if (!Number.isFinite(totalWeight) || totalWeight <= 0) {
      return withGraph ? {
        star: 0,
        lnRatio,
        columnCount: columnCount2,
        graph: {
          times: Array.from(allCorners),
          values: new Array(allCorners.length).fill(0)
        }
      } : [0, lnRatio, columnCount2];
    }
    const normCumWeights = cumWeights.map((w) => w / totalWeight);
    const percentileIndices = targetPercentiles.map((p) => bisectLeft(normCumWeights, p));
    const firstGroup = percentileIndices.slice(0, 4).map((idx) => DSorted[Math.min(idx, DSorted.length - 1)]);
    const secondGroup = percentileIndices.slice(4, 8).map((idx) => DSorted[Math.min(idx, DSorted.length - 1)]);
    const percentile93 = firstGroup.reduce((acc, v) => acc + v, 0) / firstGroup.length;
    const percentile83 = secondGroup.reduce((acc, v) => acc + v, 0) / secondGroup.length;
    let num = 0;
    let den = 0;
    for (let i = 0; i < DSorted.length; i += 1) {
      num += DSorted[i] ** 5 * wSorted[i];
      den += wSorted[i];
    }
    const weightedMean = (num / Math.max(den, 1e-9)) ** 0.2;
    let sr = 0.88 * percentile93 * 0.25 + 0.94 * percentile83 * 0.2 + weightedMean * 0.55;
    sr *= noteSeq.length / (noteSeq.length + 60);
    sr = rescaleHigh(sr) * 0.975;
    if (withGraph) {
      const DPre = applyProximityEnvelope(allCorners, DAll, noteSeq);
      const DGraph = smoothDForGraph(allCorners, DPre, noteSeq);
      return {
        star: sr,
        lnRatio,
        columnCount: columnCount2,
        graph: {
          times: Array.from(allCorners),
          values: DGraph
        }
      };
    }
    return [sr, lnRatio, columnCount2];
  }

  // build/mma/ManiaMapAnalyser by Leo_Black/js/estimator/danielEstimator.js
  function runDanielEstimatorFromText(osuText, options = {}, parsed = null) {
    const speedRate = options.speedRate ?? 1;
    const odFlag = options.odFlag ?? null;
    const cvtFlag = options.cvtFlag ?? null;
    const withGraph = options.withGraph === true;
    const danielResult = calculateDaniel(osuText, speedRate, odFlag, { withGraph }, parsed);
    if (danielResult === -3) {
      return runSunnyEstimatorFromText(osuText, {
        speedRate,
        odFlag,
        cvtFlag,
        withGraph,
        extendedEstimationRange: options.extendedEstimationRange,
        enableAlwaysShowLNDifficulty: options.enableAlwaysShowLNDifficulty
      }, parsed);
    }
    const parsedResult = normalizeReworkResult(danielResult);
    const useDanielDifficulty = parsedResult.columnCount === 4;
    const danielDifficulty = useDanielDifficulty ? estimateDanielDan(parsedResult.star) : null;
    const numericDifficulty = useDanielDifficulty ? danielDifficulty.numeric : null;
    return {
      ...parsedResult,
      estDiff: useDanielDifficulty ? danielDifficulty.label : estDiff(parsedResult.star, parsedResult.lnRatio, parsedResult.columnCount, options.extendedEstimationRange === true, options.enableAlwaysShowLNDifficulty === true),
      numericDifficulty,
      numericDifficultyHint: useDanielDifficulty && !Number.isFinite(numericDifficulty) ? "N/A" : null
    };
  }

  // build/mma/ManiaMapAnalyser by Leo_Black/js/estimator/estimatorMath.js
  function clamp(value, min, max) {
    return Math.max(min, Math.min(max, value));
  }
  function safeDiv(a, b, fallback = 0) {
    if (!Number.isFinite(a) || !Number.isFinite(b) || Math.abs(b) < 1e-9) return fallback;
    return a / b;
  }
  function fmt4(value) {
    return Number.isFinite(value) ? Number(value.toFixed(4)) : null;
  }
  function piecewiseLinear(x, knots, valueCol = 1) {
    const v = Number(x);
    if (!Number.isFinite(v) || !Array.isArray(knots) || knots.length === 0) return v;
    if (v <= knots[0][0]) return knots[0][valueCol];
    const last = knots.length - 1;
    if (v >= knots[last][0]) return knots[last][valueCol];
    for (let i = 0; i < last; i += 1) {
      const x0 = knots[i][0], y0 = knots[i][valueCol];
      const x1 = knots[i + 1][0], y1 = knots[i + 1][valueCol];
      if (v >= x0 && v <= x1) return y0 + safeDiv((v - x0) * (y1 - y0), x1 - x0, 0);
    }
    return v;
  }
  function quantileFromSorted(sortedValues, q) {
    if (!sortedValues.length) {
      return 0;
    }
    const t = clamp(Number(q), 0, 1) * (sortedValues.length - 1);
    const left = Math.floor(t);
    const right = Math.min(sortedValues.length - 1, left + 1);
    const w = t - left;
    return sortedValues[left] * (1 - w) + sortedValues[right] * w;
  }
  function powerMean(values, p) {
    if (!values.length) {
      return 0;
    }
    let acc = 0;
    for (const value of values) {
      acc += Math.pow(Math.max(value, 0), p);
    }
    return Math.pow(acc / values.length, 1 / p);
  }
  function topTailMean(sortedValues, topFraction = 0.2) {
    if (!sortedValues.length) {
      return 0;
    }
    const frac = clamp(Number(topFraction), 0.01, 1);
    const count = Math.max(1, Math.round(sortedValues.length * frac));
    const start = Math.max(0, sortedValues.length - count);
    let sum = 0;
    for (let i = start; i < sortedValues.length; i += 1) {
      sum += sortedValues[i];
    }
    return sum / count;
  }

  // build/mma/ManiaMapAnalyser by Leo_Black/js/estimator/rcDifficultyFormat.js
  var GREEK_BY_INDEX = Object.freeze([
    "Alpha",
    "Beta",
    "Gamma",
    "Delta",
    "Epsilon",
    "Emik Zeta",
    "Thaumiel Eta",
    "CloverWisp Theta",
    "Iota",
    "Kappa"
  ]);
  var RC_TIER_CANDIDATES = Object.freeze([
    Object.freeze({ suffix: "low", offset: -0.4 }),
    Object.freeze({ suffix: "mid/low", offset: -0.2 }),
    Object.freeze({ suffix: "mid", offset: 0 }),
    Object.freeze({ suffix: "mid/high", offset: 0.2 }),
    Object.freeze({ suffix: "high", offset: 0.4 })
  ]);
  var GREEK_BASE_MAP = Object.freeze({
    alpha: 11,
    beta: 12,
    gamma: 13,
    delta: 14,
    epsilon: 15,
    zeta: 16,
    eta: 17,
    theta: 18,
    iota: 19,
    kappa: 20
  });
  function clamp2(value, min, max) {
    return Math.max(min, Math.min(max, value));
  }
  function formatRcBaseLabel(base) {
    if (base <= 0) {
      const introLevel = clamp2(base + 3, 1, 3);
      return `Intro ${introLevel}`;
    }
    if (base <= 10) {
      return `Reform ${base}`;
    }
    const greekIndex = clamp2(base - 11, 0, GREEK_BY_INDEX.length - 1);
    return GREEK_BY_INDEX[greekIndex];
  }
  function numericToRcLabel(numeric) {
    const value = Number(numeric);
    if (!Number.isFinite(value)) return "Invalid";
    const clamped = clamp2(value, -2.4, 20.4);
    let bestMatch = null;
    for (let base = -2; base <= 20; base += 1) {
      for (const tier of RC_TIER_CANDIDATES) {
        const centerValue = base + tier.offset;
        const distance = Math.abs(clamped - centerValue);
        if (!bestMatch || distance < bestMatch.distance) {
          bestMatch = { base, suffix: tier.suffix, distance };
        }
      }
    }
    if (!bestMatch) return "Invalid";
    return `${formatRcBaseLabel(bestMatch.base)} ${bestMatch.suffix}`;
  }
  function parseTierAdjustment(textLower) {
    if (/\bmid\s*[/-]\s*high\b|\bmidhigh\b/i.test(textLower)) return 0.2;
    if (/\bmid\s*[/-]\s*low\b|\bmidlow\b/i.test(textLower)) return -0.2;
    if (/\blow\b/i.test(textLower)) return -0.4;
    if (/\bhigh\b/i.test(textLower)) return 0.4;
    if (/\bmid\b/i.test(textLower)) return 0;
    return 0;
  }
  function rcLabelToNumeric(label) {
    const primary = String(label ?? "").split("||")[0].replace(/\s+/g, " ").trim();
    if (!primary || /[<>]/.test(primary)) return null;
    const textLower = primary.toLowerCase();
    let base = null;
    const intro = textLower.match(/\bintro\s*([123])\b/i);
    if (intro) {
      base = Number(intro[1]) - 3;
    }
    if (base == null) {
      const numbered = textLower.match(/\b(?:reform|rework|regular)\s*(-?\d+(?:\.\d+)?)\b/i);
      if (numbered) {
        base = Number(numbered[1]);
      }
    }
    if (base == null && (/\bfinish\b/i.test(textLower) || /\bstellium\b/i.test(textLower))) {
      base = 10;
    }
    if (base == null) {
      for (const [word, value] of Object.entries(GREEK_BASE_MAP)) {
        if (new RegExp(`\\b${word}\\b`, "i").test(textLower)) {
          base = value;
          break;
        }
      }
    }
    if (base == null) {
      const plain = textLower.match(/(^|\s)(-?\d+(?:\.\d+)?)(\s|$)/);
      if (plain) {
        base = Number(plain[2]);
      }
    }
    if (!Number.isFinite(base)) return null;
    return base + parseTierAdjustment(textLower);
  }

  // build/mma/ManiaMapAnalyser by Leo_Black/js/estimator/marathonCorrection.js
  var MARATHON_DURATION_THRESHOLD_S = 300;
  var MARATHON_CORRECTION_SCALE = 0.4;
  var MARATHON_CORRECTION_CAP = 0.5;
  var MARATHON_BALANCE_RATIO = 0.45;
  var MARATHON_TAPER_LO = 10;
  var MARATHON_TAPER_HI = 16;
  function aggregateSkillsets(ettValues) {
    if (!ettValues || typeof ettValues !== "object") {
      return null;
    }
    const jk = Math.max(
      Number(ettValues.JackSpeed) || 0,
      Number(ettValues.Chordjack) || 0
    );
    const st = Math.max(
      Number(ettValues.Stream) || 0,
      Number(ettValues.Jumpstream) || 0
    );
    const te = Number(ettValues.Technical) || 0;
    const en = 0.7 * (Number(ettValues.Stamina) || 0) + 0.3 * (Number(ettValues.Handstream) || 0);
    const total = jk + st + te + en;
    if (!(total > 1)) {
      return null;
    }
    return { jk, st, te, en, total };
  }
  function computeMarathonCorrection({ durationS, ettValues = null, numeric = null }, params = null) {
    const p = {
      thresholdS: MARATHON_DURATION_THRESHOLD_S,
      scale: MARATHON_CORRECTION_SCALE,
      cap: MARATHON_CORRECTION_CAP,
      balanceRatio: MARATHON_BALANCE_RATIO,
      taperLo: MARATHON_TAPER_LO,
      taperHi: MARATHON_TAPER_HI,
      ...params || {}
    };
    if (!(Number(durationS) > p.thresholdS)) {
      return 0;
    }
    if (typeof numeric !== "number" || !Number.isFinite(numeric)) {
      return 0;
    }
    const num = numeric;
    const agg = aggregateSkillsets(ettValues);
    if (!agg || Math.max(agg.jk, agg.st, agg.te, agg.en) / agg.total >= p.balanceRatio) {
      return 0;
    }
    const excessMin = (Number(durationS) - p.thresholdS) / 60;
    const raw = Math.min(p.cap, p.scale * Math.log(1 + excessMin));
    if (raw <= 0) {
      return 0;
    }
    let taper = 1;
    if (num >= p.taperHi) {
      taper = 0;
    } else if (num > p.taperLo) {
      taper = (p.taperHi - num) / (p.taperHi - p.taperLo);
    }
    if (!(taper > 0)) {
      return 0;
    }
    return raw * taper;
  }

  // build/mma/ManiaMapAnalyser by Leo_Black/js/estimator/azusaEstimator.js
  var AZUSA_CONFIG = Object.freeze({
    rcLnRatioLimit: 0.18,
    minNotes: 80,
    rowToleranceMs: 2,
    skillWeights: Object.freeze({
      speed: 0.36,
      stamina: 0.24,
      chord: 0.12,
      tech: 0.16,
      jack: 0.12
    }),
    localPower: 2.15,
    decayWindowsMs: Object.freeze([140, 280, 560, 980]),
    decayWeights: Object.freeze([0.34, 0.3, 0.22, 0.14]),
    lengthRefNotes: 600,
    lengthExponent: 0.22,
    lengthCap: 3.5
  });
  var AZUSA_CALIBRATION_LOW_BLOCKS = Object.freeze([
    [1.922, 1.922, 1],
    [2.366, 2.7684, 1.6667],
    [2.8394, 2.8394, 2],
    [2.8584, 3.7162, 2.3333],
    [3.7798, 3.7798, 3],
    [3.8667, 3.8667, 3],
    [4.2067, 5.2039, 4.3333],
    [5.2506, 5.7713, 5.0667],
    [5.8603, 6.1512, 5.3333],
    [6.3292, 6.8785, 6],
    [7.1715, 7.3617, 6.2],
    [7.4079, 7.8734, 7.2],
    [8.016, 8.4003, 8.25],
    [8.4133, 8.4133, 9],
    [8.9031, 9.4775, 9.5667],
    [9.6488, 9.6488, 10],
    [9.8301, 9.8301, 10.3]
  ]);
  var AZUSA_CALIBRATION_HIGH_BLOCKS = Object.freeze([
    [11.4336, 11.4336, 10.4],
    [11.4436, 11.4436, 10.5],
    [11.6012, 11.6665, 10.65],
    [11.6696, 12.2317, 11.5],
    [12.3295, 12.3919, 11.75],
    [12.5238, 12.5238, 12],
    [12.5318, 12.8329, 12.14],
    [12.8605, 12.9781, 12.28],
    [12.9868, 13.117, 12.78],
    [13.2003, 13.4418, 12.7857],
    [13.466, 13.5829, 12.925],
    [13.6044, 13.9924, 13.3667],
    [14.0583, 14.0583, 13.4],
    [14.0795, 14.2266, 13.46],
    [14.2346, 14.2346, 13.6],
    [14.2414, 14.2414, 13.7],
    [14.2903, 14.2903, 14],
    [14.3258, 14.476, 14.12],
    [14.5365, 14.6006, 14.1333],
    [14.7269, 14.8716, 14.1333],
    [15.0048, 15.0048, 14.4],
    [15.0521, 15.0521, 14.4],
    [15.0521, 15.0521, 14.4],
    [15.095, 15.095, 14.4],
    [15.2335, 15.2335, 14.4],
    [15.2388, 15.5821, 14.7385],
    [15.6977, 15.7002, 14.85],
    [15.7535, 16.1593, 15.0667],
    [16.2009, 16.2958, 15.1],
    [16.3172, 16.4748, 15.76],
    [16.562, 16.9083, 15.9833],
    [16.9485, 16.9485, 16],
    [17.0216, 17.3799, 16.1],
    [17.4616, 17.4616, 16.4],
    [17.5167, 17.5167, 16.4],
    [17.5306, 17.9077, 16.64],
    [18.1973, 18.1973, 17.2],
    [18.2026, 18.2026, 17.2],
    [18.4562, 19.3477, 17.95],
    [19.3477, 20.5, 18.2],
    [20.5, 22, 18.6],
    [22, 24, 19.2],
    [24, 27, 20]
  ]);
  var AZUSA_ISOTONIC_POINTS = Object.freeze([
    [1.3868, 1],
    [1.4574, 1],
    [1.5361, 1],
    [1.632, 1.5],
    [1.9833, 2.58],
    [2.2465, 2.6],
    [2.3344, 2.8],
    [2.5779, 3.45],
    [3.8277, 3.6],
    [4.2824, 4.3429],
    [4.5665, 4.625],
    [4.8016, 4.675],
    [4.9529, 5.15],
    [5.1029, 5.4],
    [5.2475, 5.475],
    [5.5039, 5.9],
    [5.6951, 6.0143],
    [5.9213, 6.4],
    [6.0093, 6.9],
    [6.1337, 7.2],
    [6.7092, 7.44],
    [7.2846, 7.5],
    [7.4233, 7.8],
    [7.979, 8.6],
    [8.2927, 8.6143],
    [9.0829, 9.5],
    [9.4639, 9.6154],
    [9.8115, 10],
    [9.8344, 10.4],
    [10.0013, 10.4],
    [10.0778, 10.5],
    [10.1054, 10.5],
    [10.1435, 10.6],
    [10.4782, 10.6462],
    [10.8866, 10.8],
    [11.0934, 11.1727],
    [11.3266, 11.2867],
    [11.497, 11.4],
    [11.6024, 11.475],
    [11.6947, 11.6],
    [11.8932, 12.0636],
    [12.0076, 12.3],
    [12.2947, 12.415],
    [12.7583, 12.45],
    [12.8756, 12.9],
    [12.9268, 12.9],
    [13.0042, 13.2],
    [13.2387, 13.2694],
    [13.462, 13.44],
    [13.5467, 13.5],
    [13.6016, 13.7375],
    [13.9609, 13.95],
    [14.1414, 14.025],
    [14.2226, 14.0762],
    [14.3178, 14.1273],
    [14.3786, 14.1643],
    [14.4421, 14.2182],
    [14.4825, 14.3],
    [14.5063, 14.375],
    [14.5452, 14.4778],
    [14.6359, 14.585],
    [14.7301, 14.6389],
    [14.8846, 14.7906],
    [15.0424, 14.9263],
    [15.2159, 15.0944],
    [15.3942, 15.1875],
    [15.538, 15.33],
    [15.8096, 15.532],
    [16.0262, 16.1],
    [16.0702, 16.1],
    [16.2738, 16.1267],
    [16.4723, 16.3579],
    [16.7156, 16.8],
    [17.1446, 17.06],
    [17.5478, 17.2],
    [17.6403, 17.2],
    [17.7603, 17.2],
    [17.8264, 17.6],
    [18.1258, 17.975],
    [18.5, 18.2],
    [19.2, 18.7],
    [20, 19.2],
    [21.2, 19.8],
    [22.5, 20]
  ]);
  function buildErrorResult(code, message, extras = {}) {
    return {
      star: Number.NaN,
      lnRatio: Number.isFinite(extras.lnRatio) ? extras.lnRatio : 0,
      columnCount: Number.isFinite(extras.columnCount) ? extras.columnCount : 0,
      estDiff: `Invalid: ${message}`,
      numericDifficulty: null,
      numericDifficultyHint: code,
      graph: null,
      rawNumericDifficulty: null,
      debug: {
        code,
        message
      }
    };
  }
  function piecewiseBlock(x, blocks) {
    const v = Number(x);
    if (!Number.isFinite(v) || !Array.isArray(blocks) || blocks.length === 0) return v;
    if (v <= blocks[0][0]) return blocks[0][2];
    const last = blocks.length - 1;
    for (let i = 0; i < blocks.length; i += 1) {
      const [x0, x1, y] = blocks[i];
      if (v >= x0 && v <= x1) return y;
      if (i < last && v > x1 && v < blocks[i + 1][0]) {
        const t = safeDiv(v - x1, blocks[i + 1][0] - x1, 0);
        return y * (1 - t) + blocks[i + 1][2] * t;
      }
    }
    return blocks[last][2];
  }
  function estimateDanielNumeric(result) {
    const numericRaw = result?.numericDifficulty;
    if (typeof numericRaw === "number" && Number.isFinite(numericRaw)) {
      return numericRaw;
    }
    if (typeof numericRaw === "string" && numericRaw.trim().length > 0) {
      const parsed = Number(numericRaw);
      if (Number.isFinite(parsed)) {
        return parsed;
      }
    }
    const star = Number(result?.star);
    if (!Number.isFinite(star)) {
      return null;
    }
    if (star >= 6.56) {
      const normalized = clamp((star - 6.56) / 0.58, 0, 9.99);
      return Number((11 + normalized).toFixed(2));
    }
    const lowPart = -2 + 13 * Math.pow(clamp(star / 6.56, 0, 1), 1.72);
    return Number(lowPart.toFixed(2));
  }
  function hasDanielNativeNumeric(result) {
    const raw = result?.numericDifficulty;
    if (typeof raw === "number") {
      return Number.isFinite(raw);
    }
    if (typeof raw === "string" && raw.trim().length > 0) {
      return Number.isFinite(Number(raw));
    }
    return false;
  }
  function estimateSunnyNumeric(result) {
    const star = Number(result?.star);
    if (!Number.isFinite(star)) {
      return null;
    }
    const numeric = 2.85 + 1.33 * star;
    return Number(clamp(numeric, -2, 20).toFixed(2));
  }
  function buildTapNotes(parsed) {
    const taps = [];
    const columns = parsed.columns || [];
    const starts = parsed.noteStarts || [];
    for (let i = 0; i < columns.length; i += 1) {
      const col = Number(columns[i]);
      const time = Number(starts[i]);
      if (!Number.isFinite(col) || !Number.isFinite(time)) {
        continue;
      }
      taps.push({
        t: time,
        c: col,
        hand: col < 2 ? 0 : 1,
        rowSize: 1
      });
    }
    taps.sort((a, b) => {
      if (a.t !== b.t) return a.t - b.t;
      return a.c - b.c;
    });
    return taps;
  }
  function annotateRows(taps, toleranceMs) {
    if (!taps.length) {
      return;
    }
    let rowStart = 0;
    for (let i = 1; i <= taps.length; i += 1) {
      const shouldFlush = i === taps.length || Math.abs(taps[i].t - taps[rowStart].t) > toleranceMs;
      if (!shouldFlush) {
        continue;
      }
      const rowSize = i - rowStart;
      for (let j = rowStart; j < i; j += 1) {
        taps[j].rowSize = rowSize;
      }
      rowStart = i;
    }
  }
  function expDecayFactor(dtMs, tauMs) {
    if (!Number.isFinite(dtMs) || dtMs <= 0) {
      return 1;
    }
    return Math.exp(-dtMs / tauMs);
  }
  function skillFromStates(states) {
    let sum = 0;
    for (let i = 0; i < states.length; i += 1) {
      sum += states[i] * AZUSA_CONFIG.decayWeights[i];
    }
    return sum;
  }
  function buildDifficultyCurve(taps) {
    const states = {
      speed: Array.from({ length: AZUSA_CONFIG.decayWindowsMs.length }, () => 0),
      stamina: Array.from({ length: AZUSA_CONFIG.decayWindowsMs.length }, () => 0),
      chord: Array.from({ length: AZUSA_CONFIG.decayWindowsMs.length }, () => 0),
      tech: Array.from({ length: AZUSA_CONFIG.decayWindowsMs.length }, () => 0),
      jack: Array.from({ length: AZUSA_CONFIG.decayWindowsMs.length }, () => 0)
    };
    const lastByColumn = [-1e9, -1e9, -1e9, -1e9];
    const lastByHand = [-1e9, -1e9];
    const density250 = [];
    const density500 = [];
    const jackRawSeries = [];
    const columnCounts = [0, 0, 0, 0];
    let chordNoteCount = 0;
    let cursor250 = 0;
    let cursor500 = 0;
    const local = [];
    const speedSeries = [];
    const staminaSeries = [];
    const chordSeries = [];
    const techSeries = [];
    const jackSeries = [];
    const times = [];
    let prevTime = taps[0]?.t ?? 0;
    let prevAny1 = -1e9;
    let prevAny2 = -1e9;
    let prevCol = 0;
    for (let i = 0; i < taps.length; i += 1) {
      const note = taps[i];
      const t = note.t;
      const c = note.c;
      columnCounts[c] += 1;
      if (note.rowSize >= 2) {
        chordNoteCount += 1;
      }
      const dtGlobal = i === 0 ? 0 : Math.max(0, t - prevTime);
      const dtSame = Math.max(0, t - lastByColumn[c]);
      const dtHand = Math.max(0, t - lastByHand[note.hand]);
      const dtAny = Math.max(0, t - prevAny1);
      while (cursor250 < i && t - taps[cursor250].t > 250) cursor250 += 1;
      while (cursor500 < i && t - taps[cursor500].t > 500) cursor500 += 1;
      const d250 = (i - cursor250 + 1) / 0.25;
      const d500 = (i - cursor500 + 1) / 0.5;
      density250.push(d250);
      density500.push(d500);
      const jack = Math.pow(190 / (dtSame + 35), 1.16);
      jackRawSeries.push(jack);
      const stream = Math.pow(170 / (dtAny + 30), 1.07);
      const handStream = Math.pow(185 / (dtHand + 42), 1.08);
      const movement = Math.abs(c - prevCol) / 3;
      const rhythmRatio = safeDiv(Math.max(dtAny, 1), Math.max(t - prevAny2, 1), 1);
      const rhythmChaos = Math.abs(Math.log2(clamp(rhythmRatio, 0.2, 5)));
      const rowChord = Math.max(0, note.rowSize - 1);
      const chord = Math.pow(rowChord + 1, 1.22) - 1;
      const speedInput = 0.6 * stream + 0.3 * handStream + 0.1 * jack;
      const jackInput = jack * (1 + 0.15 * chord);
      const staminaInput = 0.48 * (d500 / 11) + 0.27 * (d250 / 15) + 0.25 * stream;
      const chordInput = chord * (1 + 0.1 * Math.min(1.5, stream));
      const techInput = 0.45 * rhythmChaos + 0.3 * movement + 0.25 * (rowChord > 0 ? 1 + 0.3 * rowChord : 0);
      for (let j = 0; j < AZUSA_CONFIG.decayWindowsMs.length; j += 1) {
        const tau = AZUSA_CONFIG.decayWindowsMs[j];
        const decay = expDecayFactor(dtGlobal, tau);
        states.speed[j] = states.speed[j] * decay + speedInput;
        states.stamina[j] = states.stamina[j] * decay + staminaInput;
        states.chord[j] = states.chord[j] * decay + chordInput;
        states.tech[j] = states.tech[j] * decay + techInput;
        states.jack[j] = states.jack[j] * decay + jackInput;
      }
      const speedSkill = skillFromStates(states.speed);
      const staminaSkill = skillFromStates(states.stamina);
      const chordSkill = skillFromStates(states.chord);
      const techSkill = skillFromStates(states.tech);
      const jackSkill = skillFromStates(states.jack);
      const p = AZUSA_CONFIG.localPower;
      const sw = AZUSA_CONFIG.skillWeights;
      const combined = Math.pow(
        (sw.speed * Math.pow(Math.max(speedSkill, 0), p) + sw.stamina * Math.pow(Math.max(staminaSkill, 0), p) + sw.chord * Math.pow(Math.max(chordSkill, 0), p) + sw.tech * Math.pow(Math.max(techSkill, 0), p) + sw.jack * Math.pow(Math.max(jackSkill, 0), p)) / (sw.speed + sw.stamina + sw.chord + sw.tech + sw.jack),
        1 / p
      );
      local.push(combined);
      speedSeries.push(speedSkill);
      staminaSeries.push(staminaSkill);
      chordSeries.push(chordSkill);
      techSeries.push(techSkill);
      jackSeries.push(jackSkill);
      times.push(t);
      prevAny2 = prevAny1;
      prevAny1 = t;
      prevTime = t;
      prevCol = c;
      lastByColumn[c] = t;
      lastByHand[note.hand] = t;
    }
    return {
      local,
      speedSeries,
      staminaSeries,
      chordSeries,
      techSeries,
      jackSeries,
      times,
      density250,
      density500,
      jackRawSeries,
      columnCounts,
      chordNoteCount
    };
  }
  function computeAzusaNumericFromCurve(curve, noteCount) {
    const local = curve.local;
    if (!local.length) {
      return 0;
    }
    const summarize = (values) => {
      const sorted = [...values].sort((a, b) => a - b);
      const q97 = quantileFromSorted(sorted, 0.97);
      const q94 = quantileFromSorted(sorted, 0.94);
      const q90 = quantileFromSorted(sorted, 0.9);
      const q75 = quantileFromSorted(sorted, 0.75);
      const q50 = quantileFromSorted(sorted, 0.5);
      const tailCount = Math.max(8, Math.floor(sorted.length * 0.04));
      const tailSlice = sorted.slice(sorted.length - tailCount);
      const tailMean = tailSlice.reduce((acc, value) => acc + value, 0) / tailSlice.length;
      const pm = powerMean(values, 2.6);
      return { q97, q94, q90, q75, q50, tailMean, pm };
    };
    const speed = summarize(curve.speedSeries);
    const stamina = summarize(curve.staminaSeries);
    const chord = summarize(curve.chordSeries);
    const tech = summarize(curve.techSeries);
    const jack = summarize(curve.jackSeries);
    const density250 = powerMean(curve.density250, 1.18);
    const density500 = powerMean(curve.density500, 1.12);
    const { lengthRefNotes, lengthExponent, lengthCap } = AZUSA_CONFIG;
    const lengthBoost = Math.min(lengthCap, Math.pow(Math.max(noteCount, 1) / lengthRefNotes, lengthExponent));
    const peakBlend = 0.26 * speed.q97 + 0.22 * stamina.q97 + 0.1 * chord.q97 + 0.1 * tech.q97 + 0.1 * jack.q97 + 0.06 * speed.q90 + 0.04 * stamina.q90 + 0.02 * chord.q90 + 0.02 * tech.q90 + 0.02 * jack.q90;
    const sustainBlend = 0.18 * speed.q75 + 0.16 * stamina.q75 + 0.08 * chord.q75 + 0.06 * tech.q75 + 0.08 * jack.q75 + 0.1 * speed.tailMean + 0.08 * stamina.tailMean + 0.04 * chord.tailMean + 0.04 * tech.tailMean + 0.04 * jack.tailMean;
    const densityBlend = 0.14 * Math.log1p(density250) + 0.22 * Math.log1p(density500);
    const midBlend = 0.16 * speed.q50 + 0.13 * stamina.q50 + 0.06 * chord.q50 + 0.06 * tech.q50 + 0.06 * jack.q50;
    const raw = 0.52 * peakBlend + 0.26 * sustainBlend + 0.1 * densityBlend + 0.08 * midBlend + 0.04 * lengthBoost;
    const scaled = 0.82 + 0.43 * raw;
    const maxColumn = Math.max(...curve.columnCounts);
    const anchorImbalance = safeDiv(maxColumn / Math.max(noteCount, 1) - 0.25, 0.75, 0);
    const chordRate = safeDiv(curve.chordNoteCount, Math.max(noteCount, 1), 0);
    const jackSorted = [...curve.jackRawSeries].sort((a, b) => a - b);
    const jackQ95 = quantileFromSorted(jackSorted, 0.95);
    const chordjackBoost = clamp(
      2.5 * clamp((chordRate - 0.4) * 3.5, 0, 1) * clamp((jackQ95 - 1.25) * 2.8, 0, 1) * clamp(1 - anchorImbalance * 8, 0, 1),
      0,
      2.2
    );
    const totalTimeSec = Math.max(1, (curve.times[curve.times.length - 1] - curve.times[0]) / 1e3);
    const avgNPS = noteCount / totalTimeSec;
    const midSpeedBonus = clamp((avgNPS - 9) * 0.04, 0, 0.35) * clamp((19 - avgNPS) * 0.25, 0, 1);
    const corrected = scaled + chordjackBoost + midSpeedBonus;
    return clamp(corrected, -2, 20);
  }
  function resolveRcBlendComponents(primaryNumeric, danielNumeric, sunnyNumeric, curveHints = null) {
    const primary = Number.isFinite(primaryNumeric) ? primaryNumeric : null;
    const daniel = Number.isFinite(danielNumeric) ? danielNumeric : null;
    const sunny = Number.isFinite(sunnyNumeric) ? sunnyNumeric : null;
    if (daniel == null && primary == null && sunny == null) {
      return {
        value: null,
        lowGateSource: null,
        lowGate: null,
        highGate: null,
        lowBase: null,
        highBase: null
      };
    }
    const lowGateSource = daniel != null ? daniel : sunny ?? primary ?? 0;
    const lowGate = clamp((9.61 - lowGateSource) / 4.94, 0, 1);
    const highGate = 1 - lowGate;
    const lowBase = (() => {
      if (sunny == null) {
        return null;
      }
      let value = -8.317 + 1.536 * sunny;
      if (primary != null) {
        value += 0.011 * primary;
      }
      if (daniel != null) {
        value += 0.049 * daniel;
      }
      if (lowGate > 0) {
        const primaryPart = primary != null ? Math.max(0, primary - 10.4) : 0;
        const sunnyPart = Math.max(0, sunny - 9.84);
        const lowSunnyConvex = Math.pow(Math.max(0, 7.935 - sunny), 2);
        value += lowGate * (0.442 * sunnyPart + 0.016 * primaryPart + 0.235 * lowSunnyConvex);
      }
      return value;
    })();
    const highBase = (() => {
      const dUse = daniel != null ? daniel : sunny ?? primary;
      if (dUse == null) {
        return null;
      }
      const primaryUse = primary ?? dUse;
      const sunnyUse = sunny ?? dUse;
      let value = 0.809 * dUse + 0.057 * primaryUse + 0.165 * sunnyUse + 0.183;
      const highMask = clamp((lowGateSource - 14.83) / 2.667, 0, 1);
      if (highMask > 0) {
        value += highMask * (-0.154 * Math.max(0, primaryUse - dUse) + 0.081 * Math.max(0, sunnyUse - dUse));
      }
      const anchorImbalance = Number.isFinite(curveHints?.anchorImbalance) ? curveHints.anchorImbalance : null;
      const chordRate = Number.isFinite(curveHints?.chordRate) ? curveHints.chordRate : null;
      const jackQ95 = Number.isFinite(curveHints?.jackQ95) ? curveHints.jackQ95 : null;
      if (anchorImbalance != null && chordRate != null && jackQ95 != null) {
        const anchorLift = clamp(
          0.2 * Math.max(0, jackQ95 - 2.08) * Math.max(0, 0.24 - chordRate) * Math.max(0, anchorImbalance - 0.1),
          0,
          0.25
        );
        value += anchorLift;
      }
      return value;
    })();
    const lowLift = Number.isFinite(lowGateSource) ? Math.max(0, 9.889 - lowGateSource) * 0.257 : 0;
    if (lowBase == null && highBase == null) {
      return {
        value: null,
        lowGateSource,
        lowGate,
        highGate,
        lowBase,
        highBase
      };
    }
    if (lowBase == null) {
      return {
        value: highBase,
        lowGateSource,
        lowGate,
        highGate,
        lowBase,
        highBase
      };
    }
    if (highBase == null) {
      return {
        value: lowBase + lowLift,
        lowGateSource,
        lowGate,
        highGate,
        lowBase,
        highBase
      };
    }
    return {
      value: lowBase * lowGate + (highBase + lowLift) * highGate,
      lowGateSource,
      lowGate,
      highGate,
      lowBase,
      highBase
    };
  }
  function calibrateAzusaNumeric(value, lowGate = null, highGate = null) {
    const v = Number(value);
    if (!Number.isFinite(v)) return v;
    const low = piecewiseBlock(v, AZUSA_CALIBRATION_LOW_BLOCKS);
    const high = piecewiseBlock(v, AZUSA_CALIBRATION_HIGH_BLOCKS);
    const lg = Number.isFinite(lowGate) ? clamp(Number(lowGate), 0, 1) : null;
    const hg = Number.isFinite(highGate) ? clamp(Number(highGate), 0, 1) : null;
    if (lg == null && hg == null) return v < 11 ? low : high;
    const lw = lg ?? Math.max(0, 1 - (hg ?? 0));
    const hw = hg ?? Math.max(0, 1 - lw);
    const ws = lw + hw;
    if (ws <= 1e-6) return v < 11 ? low : high;
    return (lw * low + hw * high) / ws;
  }
  function calibrateAzusaOutputNumeric(value) {
    return piecewiseLinear(Number(value), AZUSA_ISOTONIC_POINTS, 1);
  }
  function computeCurveGapResidualCorrection(baseNumeric, blendDetails, curveStats, primaryNumeric, sunnyNumeric, danielNumeric) {
    const x = Number(baseNumeric);
    if (!Number.isFinite(x)) {
      return 0;
    }
    const highGate = Number.isFinite(blendDetails?.highGate) ? clamp(blendDetails.highGate, 0, 1) : 0;
    const primary = Number.isFinite(primaryNumeric) ? primaryNumeric : x;
    const sunny = Number.isFinite(sunnyNumeric) ? sunnyNumeric : x;
    const daniel = Number.isFinite(danielNumeric) ? danielNumeric : x;
    const ds = daniel - sunny;
    const sp = sunny - primary;
    const anchorImbalance = Number.isFinite(curveStats?.anchorImbalance) ? curveStats.anchorImbalance : 0;
    const chordRate = Number.isFinite(curveStats?.chordRate) ? curveStats.chordRate : 0;
    const jackQ95 = Number.isFinite(curveStats?.jackQ95) ? curveStats.jackQ95 : 0;
    const residual = 4.335282 + -0.170459 * x + -1.622303 * Math.max(0, 11 - x) + 1.328125 * Math.max(0, 12.5 - x) + -0.042829 * Math.max(0, 14 - x) + -0.834997 * highGate + 3.060352 * highGate * Math.max(0, 11 - x) + -1.744638 * highGate * Math.max(0, 12.5 - x) + 0.409922 * ds + 0.041072 * sp + -0.388231 * highGate * ds + -0.170185 * highGate * sp + 3.466868 * anchorImbalance + -1.743778 * chordRate + -0.094758 * jackQ95 + 2.626366 * anchorImbalance * jackQ95 + 1.836357 * chordRate * jackQ95 + -2.612648 * highGate * anchorImbalance + -2.493596 * highGate * chordRate;
    return clamp(residual, -1.2, 1.2);
  }
  function computeReferenceCorrection(azusaEst, danielNumeric, sunnyNumeric, curveHints = null) {
    const x = Number(azusaEst);
    if (!Number.isFinite(x)) return 0;
    if (x < 10 || x > 17.5) return 0;
    const daniel = Number.isFinite(danielNumeric) ? danielNumeric : null;
    const sunny = Number.isFinite(sunnyNumeric) ? sunnyNumeric : null;
    let gate2, coeffD, coeffS;
    if (x < 11.5) {
      gate2 = clamp((x - 10) / 1.5, 0, 1);
      coeffD = 0.1;
      coeffS = 0.06;
    } else if (x < 12.5) {
      gate2 = 1;
      const refD = daniel != null ? daniel : x;
      const chordRate = Number.isFinite(curveHints?.chordRate) ? curveHints.chordRate : null;
      const streamWeight = chordRate != null ? clamp((0.45 - chordRate) / 0.15, 0, 1) : 1;
      if (refD > 12 && streamWeight > 0) {
        const t = clamp((refD - 12) / 0.8, 0, 1) * streamWeight;
        coeffD = 0.2 + 0.2 * t;
        coeffS = 0.13 + 0.12 * t;
      } else {
        coeffD = 0.2;
        coeffS = 0.13;
      }
    } else if (x < 16) {
      gate2 = 1;
      coeffD = 0.4;
      coeffS = 0.25;
    } else {
      gate2 = clamp((17.5 - x) / 1.5, 0, 1);
      coeffD = 0.28;
      coeffS = 0.17;
    }
    let correction = 0;
    if (daniel != null) correction += coeffD * (daniel - x);
    if (sunny != null) correction += coeffS * (sunny - x);
    return clamp(correction * gate2, -1.2, 1.2);
  }
  function runAzusaEstimatorFromText(osuText, options = {}, parsed = null) {
    const speedRate = Number.isFinite(options.speedRate) && options.speedRate > 0 ? Number(options.speedRate) : 1;
    const withGraph = options.withGraph === true;
    const forceSunnyReferenceHo = options.forceSunnyReferenceHo !== false;
    const precomputedDanielResult = options.precomputedDanielResult || null;
    const precomputedSunnyResult = options.precomputedSunnyResult || null;
    const parser = parsed != null ? parsed : new OsuFileParser(osuText);
    if (parsed == null) parser.process();
    const parsedData = parser.getParsedData();
    const lnRatio = Number(parsedData?.lnRatio) || 0;
    const columnCount2 = Number(parsedData?.columnCount) || 0;
    if (parsedData?.status === "Fail") {
      return buildErrorResult("ParseFailed", "Beatmap parse failed", { lnRatio, columnCount: columnCount2 });
    }
    if (parsedData?.status === "NotMania") {
      return buildErrorResult("NotMania", "Beatmap mode is not mania", { lnRatio, columnCount: columnCount2 });
    }
    if (columnCount2 !== 4) {
      return buildErrorResult("UnsupportedKeys", "Azusa only supports 4K", { lnRatio, columnCount: columnCount2 });
    }
    if (lnRatio > AZUSA_CONFIG.rcLnRatioLimit) {
      return buildErrorResult(
        "UnsupportedLN",
        `Azusa RC scope rejects LN ratio ${(lnRatio * 100).toFixed(1)}%`,
        { lnRatio, columnCount: columnCount2 }
      );
    }
    const taps = buildTapNotes(parsedData);
    if (taps.length < AZUSA_CONFIG.minNotes) {
      return buildErrorResult(
        "TooShort",
        `Insufficient notes for stable estimate (${taps.length})`,
        { lnRatio, columnCount: columnCount2 }
      );
    }
    const timeScale = speedRate !== 0 ? 1 / speedRate : 1;
    const scaledTaps = timeScale === 1 ? taps : taps.map((note) => ({
      ...note,
      t: note.t * timeScale
    }));
    annotateRows(scaledTaps, AZUSA_CONFIG.rowToleranceMs * timeScale);
    const curve = buildDifficultyCurve(scaledTaps);
    const primaryNumeric = computeAzusaNumericFromCurve(curve, taps.length);
    const maxColumn = Math.max(...curve.columnCounts);
    const anchorImbalance = safeDiv(maxColumn / Math.max(taps.length, 1) - 0.25, 0.75, 0);
    const chordRate = safeDiv(curve.chordNoteCount, Math.max(taps.length, 1), 0);
    const jackSorted = [...curve.jackRawSeries].sort((a, b) => a - b);
    const jackQ95 = quantileFromSorted(jackSorted, 0.95);
    let danielNumeric = null;
    let danielResult = precomputedDanielResult || null;
    let danielHasNativeNumeric = false;
    let sunnyNumeric = null;
    let sunnyResult = precomputedSunnyResult;
    if (precomputedDanielResult) {
      danielNumeric = estimateDanielNumeric(precomputedDanielResult);
      danielHasNativeNumeric = hasDanielNativeNumeric(precomputedDanielResult);
    } else {
      try {
        danielResult = runDanielEstimatorFromText(osuText, options, parsed);
        danielNumeric = estimateDanielNumeric(danielResult);
        danielHasNativeNumeric = hasDanielNativeNumeric(danielResult);
      } catch {
        danielNumeric = null;
        danielResult = null;
        danielHasNativeNumeric = false;
      }
    }
    if (sunnyResult) {
      sunnyNumeric = estimateSunnyNumeric(sunnyResult);
    } else {
      try {
        const sunnyOptions = forceSunnyReferenceHo ? { ...options, cvtFlag: "HO" } : options;
        sunnyResult = runSunnyEstimatorFromText(osuText, sunnyOptions, parsed);
        sunnyNumeric = estimateSunnyNumeric(sunnyResult);
      } catch {
        sunnyNumeric = null;
        sunnyResult = null;
      }
    }
    let danielNumericForBlend = danielNumeric;
    if (!danielHasNativeNumeric && Number.isFinite(danielNumeric)) {
      const highSignal = Math.max(
        Number.isFinite(primaryNumeric) ? primaryNumeric : -Infinity,
        Number.isFinite(sunnyNumeric) ? sunnyNumeric : -Infinity,
        danielNumeric
      );
      if (highSignal < 14) {
        const speedDelta = speedRate - 1;
        const fallbackScale = speedDelta < 0 ? clamp(-speedDelta * 0.43, 0, 1) : clamp(speedDelta * 0.35, 0, 1);
        danielNumericForBlend = danielNumeric * fallbackScale;
      }
    }
    const blendDetails = resolveRcBlendComponents(primaryNumeric, danielNumericForBlend, sunnyNumeric, {
      anchorImbalance,
      chordRate,
      jackQ95
    });
    const numericDifficulty = blendDetails.value;
    const calibratedNumeric = calibrateAzusaNumeric(numericDifficulty, blendDetails.lowGate, blendDetails.highGate);
    const curveGapResidual = computeCurveGapResidualCorrection(
      calibratedNumeric,
      blendDetails,
      { anchorImbalance, chordRate, jackQ95 },
      primaryNumeric,
      sunnyNumeric,
      danielNumericForBlend
    );
    const preOutputNumeric = clamp(Number(calibratedNumeric) + curveGapResidual, -2, 20);
    const outputNumeric = calibrateAzusaOutputNumeric(preOutputNumeric);
    const refCorrection = computeReferenceCorrection(outputNumeric, danielNumericForBlend, sunnyNumeric, {
      chordRate
    });
    let finalNumeric = clamp(Number(outputNumeric) + refCorrection, -2, 20);
    const mc = options.marathonCorrection;
    if (mc && Number.isFinite(Number(mc.durationS))) {
      const corr = computeMarathonCorrection({
        durationS: mc.durationS,
        ettValues: mc.ettValues ?? null,
        numeric: finalNumeric
      });
      if (corr > 0) {
        finalNumeric = finalNumeric - corr;
      }
    }
    const estDiff3 = numericToRcLabel(finalNumeric);
    const result = {
      star: Number((3.4 + 0.38 * finalNumeric).toFixed(4)),
      lnRatio,
      columnCount: columnCount2,
      estDiff: estDiff3,
      numericDifficulty: Number(finalNumeric.toFixed(2)),
      numericDifficultyHint: "azusa-rc-v1",
      graph: withGraph ? sunnyResult?.graph || null : null,
      rawNumericDifficulty: Number(primaryNumeric.toFixed(4)),
      debug: {
        primaryNumeric: fmt4(primaryNumeric),
        blendNumeric: fmt4(numericDifficulty),
        danielNumeric: fmt4(danielNumeric),
        danielNumericForBlend: fmt4(danielNumericForBlend),
        danielHasNativeNumeric,
        sunnyNumeric: fmt4(sunnyNumeric),
        notes: taps.length,
        calibratedNumeric: fmt4(calibratedNumeric),
        curveStats: {
          anchorImbalance: fmt4(anchorImbalance),
          chordRate: fmt4(chordRate),
          jackQ95: fmt4(jackQ95)
        },
        curveGapResidual: fmt4(curveGapResidual),
        outputNumeric: fmt4(outputNumeric),
        postCurveGapResidual: fmt4(refCorrection),
        finalNumeric: fmt4(finalNumeric),
        blend: {
          lowGateSource: blendDetails.lowGateSource?.toFixed(4) ?? null,
          lowGate: blendDetails.lowGate?.toFixed(4) ?? null,
          highGate: blendDetails.highGate?.toFixed(4) ?? null,
          lowBase: blendDetails.lowBase?.toFixed(4) ?? null,
          highBase: blendDetails.highBase?.toFixed(4) ?? null
        }
      }
    };
    return result;
  }

  // build/mma/ManiaMapAnalyser by Leo_Black/js/estimator/roxyMetaModel.generated.js
  var ROXY_META_FEATURE_NAMES = Object.freeze(["pred_Azusa", "has_Azusa", "pred_Sunny", "has_Sunny", "pred_Daniel", "has_Daniel", "pred_Roxy", "has_Roxy", "pred_min", "pred_max", "pred_mean", "pred_median", "pred_range", "diff_Azusa_Daniel", "absdiff_Azusa_Daniel", "diff_Azusa_Sunny", "absdiff_Azusa_Sunny", "diff_Azusa_Roxy", "absdiff_Azusa_Roxy", "diff_Daniel_Sunny", "absdiff_Daniel_Sunny", "diff_Daniel_Roxy", "absdiff_Daniel_Roxy", "diff_Sunny_Roxy", "absdiff_Sunny_Roxy", "roxy_logRaw", "roxy_rawAgg", "roxy_preNumeric", "roxy_rawNumeric", "roxy_finalNumeric", "corr_lowCj", "corr_highStream", "corr_highCjDamp", "corr_courseBreakDamp", "corr_courseSustainLift", "corr_denseJsLift", "corr_denseJsDamp", "corr_anchorLift", "corr_handBiasLift", "corr_total", "speed_aggregate", "speed_q97", "speed_q90", "speed_q75", "speed_q50", "speed_tailMean", "speed_powerMean", "handStream_aggregate", "handStream_q97", "handStream_q90", "handStream_q75", "handStream_q50", "handStream_tailMean", "handStream_powerMean", "jack_aggregate", "jack_q97", "jack_q90", "jack_q75", "jack_q50", "jack_tailMean", "jack_powerMean", "chordjack_aggregate", "chordjack_q97", "chordjack_q90", "chordjack_q75", "chordjack_q50", "chordjack_tailMean", "chordjack_powerMean", "tech_aggregate", "tech_q97", "tech_q90", "tech_q75", "tech_q50", "tech_tailMean", "tech_powerMean", "stamina_aggregate", "stamina_q97", "stamina_q90", "stamina_q75", "stamina_q50", "stamina_tailMean", "stamina_powerMean", "course_aggregate", "course_q97", "course_q90", "course_q75", "course_q50", "course_tailMean", "course_powerMean", "stat_activeDurationSec", "stat_breakCount", "stat_breakDensity", "stat_avgNps", "stat_chordRate", "stat_threeRate", "stat_overlapRate", "stat_rotationRate", "stat_sameHandQ10", "stat_fastJackRate", "stat_anchorRate", "stat_anchorImbalance", "stat_handBias", "stat_peakToSustainGap", "stat_rows", "stat_taps", "logAvgNps", "logDuration", "chordFast", "chordOverlap", "rotationInvQ10", "breakPeak"]);
  var ROXY_META_MEAN = Object.freeze([
    13.99407115,
    1,
    14.08300395,
    0,
    14.31818182,
    1,
    13.23320158,
    1,
    12.87747036,
    14.58498024,
    13.90711462,
    14.08300395,
    1.707509881,
    -0.3241106719,
    0.3280632411,
    -0.08893280632,
    0.09288537549,
    0.7608695652,
    1.472332016,
    0.2351778656,
    0.2351778656,
    1.084980237,
    1.614624506,
    0.8498023715,
    1.37944664,
    6.118859289,
    590.8364377,
    11.14930415,
    11.20891739,
    13.24913043,
    2067193676e-13,
    0.07657193676,
    -0.06567391304,
    0,
    1557312253e-13,
    7679841897e-13,
    -0.08395019763,
    0.1315304348,
    0,
    0.05961166008,
    20.02753913,
    21.38759051,
    19.72016166,
    18.51093399,
    16.92017905,
    22.27442885,
    16.40780791,
    21.1126081,
    22.53447115,
    21.01330435,
    19.58667055,
    17.58962312,
    23.31977648,
    17.14301423,
    14.61580375,
    15.4148498,
    14.55782549,
    13.8734664,
    12.59043162,
    15.91995356,
    12.12490356,
    4.414443478,
    4.940650593,
    4.369996245,
    3.828207312,
    2.920874704,
    5.149535573,
    3.23658083,
    10.93377134,
    11.40400079,
    10.99463024,
    10.55015356,
    9.75739249,
    11.59002628,
    9.371550198,
    2435.667551,
    2644.907271,
    2500.770176,
    2238.645679,
    1773.714567,
    2677.76355,
    1855.459146,
    6035.25747,
    6633.54788,
    6201.030202,
    5416.267261,
    4295.602775,
    6695.509235,
    4485.545703,
    159.5364466,
    2.579051383,
    1.006226482,
    22.59426719,
    0.4936743083,
    0.2052881423,
    0.3725033597,
    0.4881197628,
    62.30652174,
    0.4622367589,
    0.8893750988,
    0.01783675889,
    0.0137173913,
    0.1633620553,
    2206.442688,
    3583.476285,
    3.148562838,
    4.98786002,
    0.240224622,
    0.2426438835,
    0.01033749559,
    0.1668813957
  ]);
  var ROXY_META_SCALE = Object.freeze([
    1.485757292,
    1,
    1.383495197,
    1,
    1.539835169,
    1,
    1.299499914,
    1,
    1.316063091,
    1.30432986,
    1.217570953,
    1.383495197,
    1.235757967,
    0.4722451836,
    0.4695079882,
    0.2915070007,
    0.2902717391,
    1.719491386,
    1.169534761,
    0.4241099352,
    0.4241099352,
    1.733958578,
    1.255699873,
    1.59828526,
    1.172095051,
    0.7386498169,
    458.7487828,
    4.547778069,
    4.809614133,
    1.30513157,
    0.004645440017,
    0.1666482721,
    0.1402520748,
    1,
    0.001612910106,
    0.005625938893,
    0.1137159356,
    0.1119431917,
    1,
    0.3898755355,
    9.752624696,
    10.2753712,
    10.14426866,
    9.756573098,
    8.943656941,
    10.27623508,
    8.176354931,
    10.50559372,
    11.025688,
    10.83311588,
    10.39911753,
    9.452754415,
    11.07799766,
    8.740502952,
    4.14198942,
    4.455560145,
    4.158192726,
    3.958904574,
    3.840183903,
    4.577461539,
    3.532858752,
    2.565738335,
    2.725654375,
    2.676352081,
    2.576297345,
    2.152893151,
    2.724075074,
    2.029878486,
    3.792824226,
    3.929029106,
    3.901030084,
    3.799350579,
    3.539904619,
    3.911029411,
    3.259293279,
    1362.808624,
    1485.534974,
    1418.073057,
    1261.762715,
    1014.11845,
    1494.610014,
    1035.484566,
    7352.587791,
    8079.71129,
    7487.28404,
    6593.457022,
    5552.934823,
    8159.480561,
    5539.197056,
    78.16833362,
    3.76727587,
    1.569502183,
    3.707298744,
    0.2717896395,
    0.1968360349,
    0.2247061004,
    0.2333941277,
    24.83493843,
    0.1335175087,
    0.06029269331,
    0.01207185963,
    0.01210519822,
    0.05796465243,
    1280.97053,
    1800.572703,
    0.1585167965,
    0.4090934923,
    0.1636416935,
    0.2354452328,
    0.007273288778,
    0.2475852876
  ]);
  var ROXY_META_BETA = Object.freeze([
    13.94531991,
    0.1028295698,
    0,
    0.1096912064,
    0,
    0.1032960904,
    0,
    0.03658032324,
    0,
    0.08594170782,
    0.07246088493,
    0.1049491446,
    0.1096912064,
    -0.0150448666,
    -0.01329641846,
    -0.01769646055,
    0.003507723248,
    -0.05377831512,
    0.06120627128,
    -0.02214000822,
    0.01721651595,
    0.01721651595,
    0.06431689155,
    -0.002374364104,
    0.06520809082,
    -0.008773336392,
    -0.01955694183,
    -0.003050254281,
    0.05528928641,
    0.05414234681,
    0.1253692137,
    -0.6205585912,
    0.02827353447,
    -0.01967131077,
    0,
    0.03457762233,
    0.002429265409,
    0.1383010735,
    -0.05151267072,
    0,
    0.02286339084,
    -0.1059636694,
    -0.05446082592,
    -0.2000886352,
    0.0154162542,
    0.1510423009,
    -0.2074011233,
    -0.1534687375,
    -0.02339914388,
    0.130980351,
    -0.1363329327,
    -0.02030470488,
    0.07783921981,
    -0.1178157798,
    -0.1423102084,
    0.1313617262,
    0.07348164823,
    0.2271886428,
    0.2292433087,
    0.06336487398,
    0.1292671272,
    -0.04808627663,
    0.08335387215,
    -0.09778770122,
    0.293727867,
    0.1387729432,
    0.04406376448,
    0.1328077479,
    -0.01231437421,
    0.06990435437,
    0.235996235,
    0.1122922295,
    0.05175169742,
    -0.1978061728,
    -0.01896381613,
    -0.277378513,
    -0.01093336702,
    -0.01771342036,
    -0.005143021208,
    -0.1282282894,
    0.1644611932,
    -0.03088040359,
    0.181907837,
    -0.01028967072,
    0.04028066208,
    -0.1429877203,
    -0.04588214911,
    0.01842226346,
    0.01439542649,
    0.1468768003,
    -0.03427188047,
    -0.03866936129,
    0.02078679488,
    -0.2383052597,
    -0.06855945226,
    -0.01705118822,
    0.06794283084,
    0.2440050137,
    0.02839097057,
    0.09948394205,
    0.04471219227,
    0.009500138267,
    0.008611317563,
    -0.03470732132,
    -0.08547611354,
    0.1286741473,
    0.1294127558,
    -0.1237148849,
    -0.1501907205,
    0.08870874647,
    0.1082648154,
    0.01439630017
  ]);
  function clamp3(value, min, max) {
    return Math.max(min, Math.min(max, value));
  }
  var ROXY_META_DEGENERATE_FEATURES = /* @__PURE__ */ new Set([
    "corr_lowCj"
  ]);
  function evaluateRoxyMetaModel(features) {
    if (!Array.isArray(features) || features.length !== ROXY_META_FEATURE_NAMES.length) {
      return Number.NaN;
    }
    let value = ROXY_META_BETA[0];
    for (let i = 0; i < ROXY_META_FEATURE_NAMES.length; i += 1) {
      const scale = ROXY_META_SCALE[i] || 1;
      let z = (Number(features[i]) - ROXY_META_MEAN[i]) / scale;
      if (ROXY_META_DEGENERATE_FEATURES.has(ROXY_META_FEATURE_NAMES[i])) {
        const offZ = Math.abs(ROXY_META_MEAN[i] / scale);
        z = clamp3(z, -offZ, offZ);
      }
      value += ROXY_META_BETA[i + 1] * z;
    }
    return clamp3(value, -2, 30);
  }

  // build/mma/ManiaMapAnalyser by Leo_Black/js/estimator/roxyEstimator.js
  var ROXY_CONFIG = Object.freeze({
    rcLnRatioLimit: 0.18,
    minNotes: 80,
    rowToleranceMs: 2,
    entropyWindowMs: 750,
    npsWindowsMs: Object.freeze([1e3, 4e3]),
    sectionMs: 400,
    sectionDecay: 0.9,
    sectionEmaAlpha: 0.15,
    correctionClamp: 1.25,
    rawMap: Object.freeze({
      p02: 3.9947,
      p98: 7.5454
    }),
    streamWeights: Object.freeze({
      speed: 0.22,
      handStream: 0.18,
      jack: 0.16,
      chordjack: 0.16,
      tech: 0.12,
      stamina: 0.11,
      course: 0.05
    }),
    streams: Object.freeze({
      speed: Object.freeze({ burstTau: 220, staminaTau: 1600, burstMix: 0.78 }),
      handStream: Object.freeze({ burstTau: 260, staminaTau: 2200, burstMix: 0.8 }),
      jack: Object.freeze({ burstTau: 300, staminaTau: 1800, burstMix: 0.88 }),
      chordjack: Object.freeze({ burstTau: 260, staminaTau: 2400, burstMix: 0.82 }),
      tech: Object.freeze({ burstTau: 450, staminaTau: 3200, burstMix: 0.7 }),
      stamina: Object.freeze({ burstTau: 1200, staminaTau: 1e4, burstMix: 0.58 }),
      course: Object.freeze({ burstTau: 3e4, staminaTau: 12e4, burstMix: 0.35 })
    }),
    isotonicKnots: Object.freeze([
      [-2.625, 2.4444],
      [-2.5, 2.9],
      [-2.1782, 3.2],
      [-1.6429, 3.4667],
      [-0.8081, 4.9333],
      [-0.5781, 5],
      [-0.3751, 5.125],
      [0.0878, 5.7],
      [0.5414, 7.35],
      [0.7248, 9.6],
      [1.2435, 9.7625],
      [2.21, 9.8379],
      [3.3439, 10.381],
      [4.1521, 10.8619],
      [4.677, 12.2111],
      [7.5944, 12.8954],
      [10.3796, 12.9333],
      [10.7539, 13.1211],
      [11.2944, 13.1733],
      [12.4106, 13.4225],
      [13.3667, 13.7143],
      [14.0177, 14.0761],
      [15.2659, 14.1489],
      [16.4144, 14.3],
      [16.9566, 14.3174],
      [17.508, 14.6],
      [17.9004, 14.8917],
      [18.187, 15],
      [18.516, 15.0636],
      [19.587, 15.2889],
      [20.2551, 15.6111],
      [21.0298, 16],
      [21.3373, 16.5833]
    ])
  });
  var STREAM_NAMES = Object.freeze(Object.keys(ROXY_CONFIG.streamWeights));
  var STREAM_INPUT_BY_NAME = Object.freeze({
    speed: "speedIn",
    handStream: "handIn",
    jack: "jackIn",
    chordjack: "chordjackIn",
    tech: "techIn",
    stamina: "staminaIn",
    course: "courseIn"
  });
  var ROXY_THETA_HIGH_NUMERIC = 18.4;
  var ROXY_THETA_HIGH_LABEL = "> CloverWisp Theta high";
  var ROXY_NUMERIC_OUTPUT_MAX = 30;
  var ROXY_OD_NEUTRAL = 9;
  var ROXY_CANONICAL_FIRST_OBJECT_MS = 1e3;
  var ROXY_AZUSA_FUSION_WEIGHT = 0.4;
  var ROXY_SCOPE_MIN = 11;
  var ROXY_SCOPE_MIN_LABEL = "< Alpha Low";
  var ROXY_SCOPE_MAX = 17;
  var ROXY_SCOPE_MAX_LABEL = "> Emik Zeta high";
  function buildErrorResult2(code, message, extras = {}) {
    return {
      star: Number.NaN,
      lnRatio: Number.isFinite(extras.lnRatio) ? extras.lnRatio : 0,
      columnCount: Number.isFinite(extras.columnCount) ? extras.columnCount : 0,
      estDiff: `Invalid: ${message}`,
      numericDifficulty: null,
      numericDifficultyHint: code,
      graph: null,
      rawNumericDifficulty: null,
      debug: {
        code,
        message
      }
    };
  }
  function buildScopeResult(label, code, structuralNumeric, rawNumeric, extras) {
    return {
      star: Number((3.4 + 0.38 * structuralNumeric).toFixed(4)),
      lnRatio: Number.isFinite(extras.lnRatio) ? extras.lnRatio : 0,
      columnCount: Number.isFinite(extras.columnCount) ? extras.columnCount : 0,
      estDiff: label,
      numericDifficulty: null,
      numericDifficultyHint: code,
      graph: null,
      rawNumericDifficulty: Number.isFinite(rawNumeric) ? Number(rawNumeric.toFixed(4)) : null,
      debug: {
        code,
        message: `Roxy RC scope ${label} (structural ${Number(structuralNumeric).toFixed(2)})`,
        structuralNumeric: fmt4(structuralNumeric),
        notes: extras.notes ?? null,
        rows: extras.rows ?? null,
        ...extras.referenceDanielResult ? { referenceDanielResult: extras.referenceDanielResult } : {}
      }
    };
  }
  function numericToRoxyRcLabel(numeric) {
    const value = Number(numeric);
    if (Number.isFinite(value) && value > ROXY_THETA_HIGH_NUMERIC) {
      return ROXY_THETA_HIGH_LABEL;
    }
    return numericToRcLabel(value);
  }
  function normalizeRoxyOdFlag(options = {}) {
    const raw = options.odFlag ?? options.OD ?? options.od ?? options.overallDifficulty ?? null;
    if (raw == null || raw === "") return null;
    if (typeof raw === "number") return Number.isFinite(raw) ? raw : null;
    const text = String(raw).trim();
    if (!text) return null;
    const upper = text.toUpperCase();
    if (upper === "HR" || upper === "EZ") return upper;
    const numeric = Number.parseFloat(text);
    return Number.isFinite(numeric) ? numeric : null;
  }
  function sunnyJudgementWindowFromOd(od) {
    const value = Number(od);
    if (!Number.isFinite(value)) return null;
    const raw = 0.3 * Math.sqrt(Math.max(1e-6, (64.5 - Math.ceil(value * 3)) / 500));
    return Math.min(raw, 0.6 * (raw - 0.09) + 0.09);
  }
  function resolveRoxyOd(baseOd, odFlag) {
    const base = Number.isFinite(Number(baseOd)) ? Number(baseOd) : 8;
    if (odFlag == null) return base;
    if (odFlag === "HR") return 6.462 + 0.715 * base;
    if (odFlag === "EZ") return -20.761 + 2.566 * base;
    const numeric = Number(odFlag);
    return Number.isFinite(numeric) ? numeric : base;
  }
  function computeOdDetails(baseOd, odFlag) {
    const base = Number.isFinite(Number(baseOd)) ? Number(baseOd) : 8;
    const effective = resolveRoxyOd(base, odFlag);
    const baseWindow = sunnyJudgementWindowFromOd(ROXY_OD_NEUTRAL);
    const effectiveWindow = sunnyJudgementWindowFromOd(effective);
    const pressureRatio = baseWindow != null && effectiveWindow != null && effectiveWindow > 1e-9 ? clamp(baseWindow / effectiveWindow, 0.55, 1.85) : 1;
    return {
      base,
      neutral: ROXY_OD_NEUTRAL,
      effective,
      flag: odFlag == null ? null : String(odFlag),
      baseWindow,
      effectiveWindow,
      pressureRatio
    };
  }
  function computeOdCorrection(odDetails, numeric) {
    if (odDetails?.flag == null) return 0;
    const ratio = Number(odDetails?.pressureRatio);
    if (!Number.isFinite(ratio) || Math.abs(ratio - 1) < 1e-6) return 0;
    const difficultyGate = gate(Number(numeric), 6, 18);
    const highDifficultyGate = gate(Number(numeric), 14, 18.4);
    const correction = Math.log(ratio) * (3.2 + 1.9 * difficultyGate + 0.6 * highDifficultyGate);
    return clamp(correction, -2.2, 2.2);
  }
  function gate(value, min, max) {
    return clamp(safeDiv(value - min, max - min, 0), 0, 1);
  }
  function inverseGate(value, min, max) {
    return clamp(safeDiv(max - value, max - min, 0), 0, 1);
  }
  function strainRate(dt, base, offset, power) {
    const effective = Math.max(16, Number(dt) + offset);
    const value = Math.pow(base / effective, power);
    return Number.isFinite(value) ? Math.min(8, value) : 0;
  }
  function decayState(state, input, dt, tau) {
    const delta = Number.isFinite(dt) && dt > 0 ? dt : 0;
    const decay = Math.exp(-delta / tau);
    return state * decay + input;
  }
  function linearMap(value, x0, x1, y0, y1) {
    return y0 + safeDiv((value - x0) * (y1 - y0), x1 - x0, 0);
  }
  function quantile(values, q) {
    const sorted = values.filter((item) => Number.isFinite(item));
    if (sorted instanceof Float64Array) sorted.sort();
    else sorted.sort((a, b) => a - b);
    return quantileFromSorted(sorted, q);
  }
  function bitCount4(mask) {
    let value = mask & 15;
    value = value - (value >> 1 & 5);
    value = (value & 3) + (value >> 2 & 3);
    return value;
  }
  function entropyFromCounts(counts, total, normalizer) {
    if (!Number.isFinite(total) || total <= 0) return 0;
    let entropy = 0;
    for (let i = 0; i < counts.length; i += 1) {
      const count = counts[i];
      if (count <= 0) continue;
      const p = count / total;
      entropy -= p * Math.log2(p);
    }
    return clamp(entropy / normalizer, 0, 1);
  }
  function normalizeCvtFlag(cvtFlag) {
    const normalized = String(cvtFlag || "").trim().toUpperCase();
    if (normalized === "HO" || normalized === "IN") return normalized;
    return null;
  }
  function applyConversionFlag(parser, cvtFlag) {
    const normalized = normalizeCvtFlag(cvtFlag);
    if (normalized === "HO") {
      parser.modHO();
    } else if (normalized === "IN") {
      parser.modIN();
    }
  }
  function parseOsuCsvLine(line) {
    const parts = [];
    let current = "";
    let inQuote = false;
    for (let i = 0; i < line.length; i += 1) {
      const ch = line[i];
      if (ch === '"') {
        inQuote = !inQuote;
        current += ch;
      } else if (ch === "," && !inQuote) {
        parts.push(current);
        current = "";
      } else {
        current += ch;
      }
    }
    parts.push(current);
    return parts;
  }
  function detectFirstHitObjectTime(osuText) {
    const lines = String(osuText || "").split(/\r?\n/);
    let section = "";
    let first = Number.POSITIVE_INFINITY;
    for (const line of lines) {
      const trimmed = line.trim();
      if (!trimmed || trimmed.startsWith("//")) continue;
      if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
        section = trimmed;
        continue;
      }
      if (section !== "[HitObjects]") continue;
      const parts = parseOsuCsvLine(line);
      const time = Number(parts[2]);
      if (Number.isFinite(time)) {
        first = Math.min(first, time);
      }
    }
    return Number.isFinite(first) ? first : null;
  }
  function canonicalizeOsuTiming(osuText, speedRate) {
    const rate = Number(speedRate);
    const firstTime = detectFirstHitObjectTime(osuText);
    if (!Number.isFinite(rate) || rate <= 0 || firstTime == null) {
      return {
        text: osuText,
        speedRate: rate,
        firstTime,
        applied: false
      };
    }
    const firstScaled = firstTime / rate;
    const scaleTime = (raw) => {
      const numeric = Number(raw);
      if (!Number.isFinite(numeric)) return raw;
      const scaled = numeric / rate - firstScaled + ROXY_CANONICAL_FIRST_OBJECT_MS;
      return String(Math.floor(scaled));
    };
    const scaleBeatLength = (raw) => {
      const numeric = Number(raw);
      if (!Number.isFinite(numeric) || numeric <= 0) return raw;
      return String(Number((numeric / rate).toFixed(12)));
    };
    let section = "";
    const lines = String(osuText).split(/\r?\n/);
    const out = lines.map((line) => {
      const trimmed = line.trim();
      if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
        section = trimmed;
        return line;
      }
      if (!trimmed || trimmed.startsWith("//")) return line;
      if (section === "[TimingPoints]") {
        const parts = parseOsuCsvLine(line);
        if (parts.length > 0) {
          parts[0] = scaleTime(parts[0]);
          if (parts.length > 1) {
            parts[1] = scaleBeatLength(parts[1]);
          }
          return parts.join(",");
        }
      }
      if (section === "[Events]") {
        const parts = parseOsuCsvLine(line);
        if (String(parts[0] || "").trim() === "2" && parts.length >= 3) {
          parts[1] = scaleTime(parts[1]);
          parts[2] = scaleTime(parts[2]);
          return parts.join(",");
        }
      }
      if (section === "[HitObjects]") {
        const parts = parseOsuCsvLine(line);
        if (parts.length >= 5) {
          parts[2] = scaleTime(parts[2]);
          const type = Number(parts[3]) || 0;
          if ((type & 128) !== 0 && parts[5]) {
            const objectParams = String(parts[5]).split(":");
            objectParams[0] = scaleTime(objectParams[0]);
            parts[5] = objectParams.join(":");
          }
          return parts.join(",");
        }
      }
      return line;
    });
    return {
      text: out.join("\n"),
      speedRate: 1,
      firstTime,
      applied: true
    };
  }
  function restoreGraphTimeline(graph, timing, speedRate) {
    if (!graph || timing?.applied !== true || !Array.isArray(graph.times)) {
      return graph;
    }
    const offset = Number(timing.firstTime) / speedRate - ROXY_CANONICAL_FIRST_OBJECT_MS;
    if (!Number.isFinite(offset) || offset === 0) {
      return graph;
    }
    const { times } = graph;
    for (let i = 0; i < times.length; i += 1) {
      times[i] += offset;
    }
    return graph;
  }
  function buildTapRows(parsed, speedRate, toleranceMs) {
    const taps = [];
    const columns = Array.isArray(parsed.columns) ? parsed.columns : [];
    const starts = Array.isArray(parsed.noteStarts) ? parsed.noteStarts : [];
    const types = Array.isArray(parsed.noteTypes) ? parsed.noteTypes : [];
    for (let i = 0; i < columns.length; i += 1) {
      const rawType = Number(types[i]) || 0;
      if ((rawType & 128) !== 0) continue;
      const column = Number(columns[i]);
      const start = Number(starts[i]);
      if (!Number.isFinite(column) || column < 0 || column > 3 || !Number.isFinite(start)) {
        continue;
      }
      taps.push({
        t: start / speedRate,
        c: column
      });
    }
    taps.sort((a, b) => {
      if (a.t !== b.t) return a.t - b.t;
      return a.c - b.c;
    });
    const rows = [];
    for (let i = 0; i < taps.length; ) {
      const startTime = taps[i].t;
      let j = i;
      let mask = 0;
      let rowSize = 0;
      while (j < taps.length && Math.abs(taps[j].t - startTime) <= toleranceMs) {
        const bit = 1 << taps[j].c;
        if ((mask & bit) === 0) {
          rowSize += 1;
        }
        mask |= bit;
        j += 1;
      }
      const leftMask = mask & 3;
      const rightMask = mask & 12;
      rows.push({
        t: startTime,
        mask,
        rowSize,
        leftCount: bitCount4(leftMask),
        rightCount: bitCount4(rightMask),
        handMask: [leftMask, rightMask]
      });
      i = j;
    }
    return { taps, rows };
  }
  function computeActivityStats(rows, tapCount) {
    if (rows.length < 2) {
      return {
        inactiveMs: 0,
        breakCount: 0,
        activeDurationSec: 1,
        breakDensity: 0,
        avgNps: tapCount
      };
    }
    let inactiveMs = 0;
    let breakCount = 0;
    for (let i = 1; i < rows.length; i += 1) {
      const gap = rows[i].t - rows[i - 1].t;
      if (gap > 1e3) {
        inactiveMs += gap - 1e3;
        breakCount += 1;
      }
    }
    const durationMs = Math.max(1, rows[rows.length - 1].t - rows[0].t - inactiveMs);
    const activeDurationSec = durationMs / 1e3;
    return {
      inactiveMs,
      breakCount,
      activeDurationSec,
      breakDensity: breakCount / Math.max(activeDurationSec / 60, 1),
      avgNps: tapCount / Math.max(activeDurationSec, 1)
    };
  }
  function computeNpsRows(rows, tapTimes) {
    const windows = ROXY_CONFIG.npsWindowsMs;
    const starts = new Array(windows.length).fill(0);
    let end = 0;
    for (const row of rows) {
      while (end < tapTimes.length && tapTimes[end] <= row.t + 1e-9) {
        end += 1;
      }
      for (let w = 0; w < windows.length; w += 1) {
        const windowMs = windows[w];
        const minTime = row.t - windowMs;
        while (starts[w] < tapTimes.length && tapTimes[starts[w]] <= minTime) {
          starts[w] += 1;
        }
        const value = (end - starts[w]) / (windowMs / 1e3);
        if (windowMs === 1e3) row.nps1000 = value;
        else row.nps4000 = value;
      }
    }
  }
  function summarizeStream(values) {
    const sorted = values.filter((value) => Number.isFinite(value));
    if (sorted instanceof Float64Array) sorted.sort();
    else sorted.sort((a, b) => a - b);
    if (!sorted.length) {
      return {
        q50: 0,
        q75: 0,
        q90: 0,
        q97: 0,
        tailMean: 0,
        powerMean: 0,
        aggregate: 0
      };
    }
    const q50 = quantileFromSorted(sorted, 0.5);
    const q75 = quantileFromSorted(sorted, 0.75);
    const q90 = quantileFromSorted(sorted, 0.9);
    const q97 = quantileFromSorted(sorted, 0.97);
    const tailMean = topTailMean(sorted, 0.04);
    const pm = powerMean(sorted, 2.4);
    const aggregate = 0.3 * q97 + 0.22 * q90 + 0.18 * tailMean + 0.15 * q75 + 0.1 * pm + 0.05 * q50;
    return {
      q50,
      q75,
      q90,
      q97,
      tailMean,
      powerMean: pm,
      aggregate
    };
  }
  function computeSectionAggregate(rows, localRaw) {
    if (!rows.length || !localRaw.length) return 0;
    const firstTime = rows[0].t;
    const sectionMax = [];
    let smoothedRaw = Number(localRaw[0]) || 0;
    for (let i = 0; i < rows.length; i += 1) {
      const section = Math.max(0, Math.floor((rows[i].t - firstTime) / ROXY_CONFIG.sectionMs));
      const raw = Number(localRaw[i]) || 0;
      smoothedRaw += ROXY_CONFIG.sectionEmaAlpha * (raw - smoothedRaw);
      sectionMax[section] = Math.max(sectionMax[section] || 0, smoothedRaw);
    }
    const values = sectionMax.filter((value) => Number.isFinite(value) && value > 0).sort((a, b) => b - a);
    if (!values.length) return 0;
    let weight = 1;
    let total = 0;
    let weightTotal = 0;
    for (const value of values) {
      total += value * weight;
      weightTotal += weight;
      weight *= ROXY_CONFIG.sectionDecay;
    }
    return safeDiv(total, weightTotal, 0);
  }
  function computeRoxyCurve(rows, taps, activity) {
    const streams = {};
    const states = {};
    for (const name of STREAM_NAMES) {
      streams[name] = new Float64Array(rows.length);
      states[name] = { burst: 0, stamina: 0 };
    }
    const lastColumnTime = new Array(4).fill(Number.NaN);
    const lastHandTime = new Array(2).fill(Number.NaN);
    const prevHandMask = new Array(2).fill(0);
    const handStamina = new Array(2).fill(0);
    const columnCounts = new Array(4).fill(0);
    const dtHandValues = new Float64Array(rows.length * 2);
    let dtSameCount = 0;
    let dtHandCount = 0;
    const localRaw = new Float64Array(rows.length);
    const maskCounts = new Int32Array(16);
    const transitionCounts = new Int32Array(256);
    const entropyTimes = new Float64Array(rows.length);
    const entropyMasks = new Int32Array(rows.length);
    const entropyCodes = new Int32Array(rows.length);
    let entropyCount = 0;
    let entropyBack = 0;
    let maskTotal = 0;
    let transitionTotal = 0;
    let prevRowTime = rows.length ? rows[0].t - 1e3 : 0;
    let prevDtRow = 1e3;
    let prevMask = 0;
    let leftLoad = 0;
    let rightLoad = 0;
    let chordRows = 0;
    let threeRows = 0;
    let overlapSum = 0;
    let rotationSum = 0;
    let eligibleHandEvents = 0;
    let anchorRowStrengthSum = 0;
    let fastJackStrengthSum = 0;
    for (let i = 0; i < rows.length; i += 1) {
      const row = rows[i];
      const dtRow = i > 0 ? Math.max(1, row.t - prevRowTime) : 1e3;
      row.dtRow = dtRow;
      const leftMask = row.handMask[0];
      const rightMask = row.handMask[1];
      const handMasks = [leftMask, rightMask];
      const dtHand = [Number.NaN, Number.NaN];
      const rotation = [0, 0];
      let overlapEvents = 0;
      for (let h = 0; h < 2; h += 1) {
        if (handMasks[h] === 0) continue;
        if (Number.isFinite(lastHandTime[h])) {
          dtHand[h] = Math.max(1, row.t - lastHandTime[h]);
          dtHandValues[dtHandCount] = dtHand[h];
          dtHandCount += 1;
          eligibleHandEvents += 1;
          if ((handMasks[h] & prevHandMask[h]) === 0 && prevHandMask[h] !== 0) {
            rotation[h] = 1;
            rotationSum += 1;
          }
          if ((handMasks[h] & prevHandMask[h]) !== 0) {
            overlapEvents += 1;
          }
        }
      }
      const sameHandOverlap = overlapEvents / 2;
      overlapSum += sameHandOverlap;
      const dtSame = new Array(4).fill(Number.NaN);
      let jackMax = 0;
      let anchorRow = 0;
      for (let c = 0; c < 4; c += 1) {
        if ((row.mask & 1 << c) === 0) continue;
        columnCounts[c] += 1;
        if (Number.isFinite(lastColumnTime[c])) {
          dtSame[c] = Math.max(1, row.t - lastColumnTime[c]);
          dtSameCount += 1;
          anchorRow = Math.max(anchorRow, inverseGate(dtSame[c], 220, 260));
          fastJackStrengthSum += inverseGate(dtSame[c], 120, 150);
          jackMax = Math.max(jackMax, strainRate(dtSame[c], 185, 35, 1.18));
        }
      }
      anchorRowStrengthSum += anchorRow;
      leftLoad += row.leftCount;
      rightLoad += row.rightCount;
      if (row.rowSize >= 2) chordRows += 1;
      if (row.rowSize >= 3) threeRows += 1;
      maskCounts[row.mask] += 1;
      maskTotal += 1;
      let transitionCode = -1;
      if (i > 0) {
        transitionCode = prevMask << 4 | row.mask;
        transitionCounts[transitionCode] += 1;
        transitionTotal += 1;
      }
      entropyTimes[entropyCount] = row.t;
      entropyMasks[entropyCount] = row.mask;
      entropyCodes[entropyCount] = transitionCode;
      entropyCount += 1;
      while (entropyBack < entropyCount && entropyTimes[entropyBack] < row.t - ROXY_CONFIG.entropyWindowMs) {
        maskCounts[entropyMasks[entropyBack]] -= 1;
        maskTotal -= 1;
        if (entropyCodes[entropyBack] >= 0) {
          transitionCounts[entropyCodes[entropyBack]] -= 1;
          transitionTotal -= 1;
        }
        entropyBack += 1;
      }
      const entropy750 = entropyFromCounts(maskCounts, maskTotal, 4);
      const transitionEntropy750 = entropyFromCounts(transitionCounts, transitionTotal, 8);
      const rowChord = (row.rowSize - 1) / 3;
      const sameHandChord = (Math.max(0, row.leftCount - 1) + Math.max(0, row.rightCount - 1)) / 2;
      const handRates = [];
      for (let h = 0; h < 2; h += 1) {
        if (handMasks[h] === 0) continue;
        const handDt = Number.isFinite(dtHand[h]) ? dtHand[h] : 1e3;
        handRates.push(strainRate(handDt, 180, 40, 1.08));
        handStamina[h] = decayState(handStamina[h], strainRate(handDt, 180, 40, 1.08), handDt, 8e3);
      }
      for (let h = 0; h < 2; h += 1) {
        if (handMasks[h] !== 0) continue;
        handStamina[h] = decayState(handStamina[h], 0, dtRow, 8e3);
      }
      const handMax = handRates.length ? Math.max(...handRates) : 0;
      const handMean = handRates.length ? handRates.reduce((sum, value) => sum + value, 0) / handRates.length : 0;
      const speedIn = 0.55 * strainRate(dtRow, 155, 30, 1.06) + 0.3 * handMax + 0.15 * handMean;
      const jackIn = jackMax * (1 + 0.2 * rowChord + 0.15 * anchorRow);
      let handIn = 0;
      for (let h = 0; h < 2; h += 1) {
        if (handMasks[h] === 0) continue;
        const handDt = Number.isFinite(dtHand[h]) ? dtHand[h] : 1e3;
        handIn = Math.max(
          handIn,
          0.7 * strainRate(handDt, 180, 38, 1.1) + 0.3 * rotation[h] * strainRate(handDt, 205, 45, 1.05)
        );
      }
      const body = Math.max(0, row.rowSize - 2) * strainRate(dtRow, 150, 80, 0.85);
      const chordIn = rowChord * (1 + 0.18 * speedIn) + 0.22 * sameHandChord + body;
      const chordjackIn = rowChord * (0.55 * jackIn + 0.3 * sameHandOverlap + 0.15 * handIn);
      const rhythmChaos = i > 0 ? Math.min(2, Math.abs(Math.log2((dtRow + 24) / (prevDtRow + 24)))) / 2 : 0;
      const techIn = 0.32 * rhythmChaos + 0.24 * entropy750 + 0.24 * transitionEntropy750 + 0.2 * (row.mask !== prevMask ? 1 : 0);
      const maxHandStamina = Math.max(handStamina[0], handStamina[1]);
      const staminaIn = 0.4 * Math.log1p(row.nps1000 || 0) / Math.log(24) + 0.35 * Math.log1p(row.nps4000 || 0) / Math.log(24) + 0.25 * maxHandStamina;
      const courseIn = staminaIn * gate(activity.activeDurationSec, 90, 300) * (1 - 0.25 * gate(activity.breakDensity, 6e-3, 0.018));
      const inputs = {
        speedIn,
        handIn,
        jackIn,
        chordjackIn,
        techIn,
        staminaIn,
        courseIn
      };
      for (const name of STREAM_NAMES) {
        const streamConfig = ROXY_CONFIG.streams[name];
        const input = inputs[STREAM_INPUT_BY_NAME[name]] || 0;
        const state = states[name];
        state.burst = decayState(state.burst, input, dtRow, streamConfig.burstTau);
        state.stamina = decayState(state.stamina, input, dtRow, streamConfig.staminaTau);
        const value = streamConfig.burstMix * state.burst + (1 - streamConfig.burstMix) * state.stamina;
        streams[name][i] = value;
      }
      let raw = 0;
      for (const name of STREAM_NAMES) {
        raw += ROXY_CONFIG.streamWeights[name] * streams[name][i];
      }
      localRaw[i] = raw;
      for (let c = 0; c < 4; c += 1) {
        if ((row.mask & 1 << c) !== 0) {
          lastColumnTime[c] = row.t;
        }
      }
      for (let h = 0; h < 2; h += 1) {
        if (handMasks[h] !== 0) {
          lastHandTime[h] = row.t;
          prevHandMask[h] = handMasks[h];
        }
      }
      prevRowTime = row.t;
      prevDtRow = dtRow;
      prevMask = row.mask;
    }
    const streamSummaries = {};
    let weightedAgg = 0;
    for (const name of STREAM_NAMES) {
      const summary = summarizeStream(streams[name]);
      streamSummaries[name] = summary;
      weightedAgg += ROXY_CONFIG.streamWeights[name] * summary.aggregate;
    }
    const sectionAgg = computeSectionAggregate(rows, localRaw);
    const q97Local = quantile(localRaw, 0.97);
    const q75Local = quantile(localRaw, 0.75);
    const peakToSustainGap = clamp(safeDiv(q97Local - q75Local, Math.max(q97Local, 1e-6), 0), 0, 1);
    const finiteSameCount = dtSameCount;
    const maxColumnCount = Math.max(...columnCounts);
    const minColumnCount = Math.min(...columnCounts);
    const stats = {
      ...activity,
      chordRate: chordRows / Math.max(rows.length, 1),
      threeRate: threeRows / Math.max(rows.length, 1),
      overlapRate: overlapSum / Math.max(rows.length, 1),
      rotationRate: rotationSum / Math.max(eligibleHandEvents, 1),
      sameHandQ10: quantile(dtHandValues.subarray(0, dtHandCount), 0.1),
      fastJackRate: fastJackStrengthSum / Math.max(finiteSameCount, 1),
      anchorRate: anchorRowStrengthSum / Math.max(rows.length, 1),
      anchorImbalance: (maxColumnCount - minColumnCount) / Math.max(taps.length, 1),
      leftLoad,
      rightLoad,
      handBias: Math.abs(leftLoad - rightLoad) / Math.max(leftLoad, rightLoad, 1e-6),
      peakToSustainGap,
      columnCounts,
      rows: rows.length,
      taps: taps.length
    };
    return {
      streams,
      streamSummaries,
      weightedAgg,
      sectionAgg,
      localRaw,
      stats
    };
  }
  function computeCorrections(stats) {
    const lowCj = 0.75 * gate(stats.chordRate, 0.48, 0.68) * gate(stats.overlapRate, 0.75, 1.25) * (1 - gate(stats.avgNps, 19, 23)) * (1 - gate(stats.anchorImbalance, 0.06, 0.12));
    const highStream = 0.65 * gate(stats.rotationRate, 0.68, 0.86) * inverseGate(stats.sameHandQ10, 100, 130) * (1 - gate(stats.chordRate, 0.25, 0.42)) * (1 - gate(stats.overlapRate, 0.65, 0.95));
    const highCjDamp = -0.55 * gate(stats.chordRate, 0.78, 0.9) * gate(stats.threeRate, 0.18, 0.38) * (1 - gate(stats.fastJackRate, 0.55, 0.75));
    const courseBreakDamp = -0.7 * gate(stats.activeDurationSec, 240, 480) * gate(stats.breakDensity, 6e-3, 0.018) * gate(stats.peakToSustainGap, 0.35, 0.75) * inverseGate(stats.avgNps, 12, 18);
    const courseSustainLift = 0.3 * gate(stats.activeDurationSec, 240, 600) * inverseGate(stats.breakDensity, 4e-3, 0.012) * inverseGate(stats.peakToSustainGap, 0.15, 0.45) * gate(stats.avgNps, 15, 21);
    const denseJsLift = 0.35 * gate(stats.chordRate, 0.35, 0.52) * gate(stats.rotationRate, 0.62, 0.8) * inverseGate(stats.sameHandQ10, 90, 125);
    const denseJsDamp = -0.25 * gate(stats.chordRate, 0.58, 0.75) * inverseGate(stats.rotationRate, 0.45, 0.62);
    const anchorLift = 0.3 * gate(stats.anchorRate, 0.18, 0.38) * gate(stats.fastJackRate, 0.25, 0.55) * (1 - gate(stats.chordRate, 0.65, 0.85));
    const handBiasLift = 0.25 * gate(stats.handBias, 0.25, 0.55) * gate(stats.avgNps, 12, 20);
    const rawSum = lowCj + highStream + highCjDamp + courseBreakDamp + courseSustainLift + denseJsLift + denseJsDamp + anchorLift + handBiasLift;
    const total = clamp(rawSum, -ROXY_CONFIG.correctionClamp, ROXY_CONFIG.correctionClamp);
    return {
      lowCj,
      highStream,
      highCjDamp,
      courseBreakDamp,
      courseSustainLift,
      denseJsLift,
      denseJsDamp,
      anchorLift,
      handBiasLift,
      rawSum,
      total
    };
  }
  function computeRoxyNumeric(curve) {
    const rawAgg = 0.8 * curve.weightedAgg + 0.2 * curve.sectionAgg;
    const logRaw = Math.log1p(Math.max(0, rawAgg));
    const preNumeric = clamp(
      linearMap(logRaw, ROXY_CONFIG.rawMap.p02, ROXY_CONFIG.rawMap.p98, -2, 20),
      -2.5,
      21
    );
    const corrections = computeCorrections(curve.stats);
    const rawNumeric = preNumeric + corrections.total;
    const numeric = clamp(piecewiseLinear(rawNumeric, ROXY_CONFIG.isotonicKnots), -2, 20);
    return {
      rawAgg,
      logRaw,
      preNumeric,
      corrections,
      rawNumeric,
      numeric
    };
  }
  var ROXY_META_ALGOS = Object.freeze(["Azusa", "Sunny", "Daniel", "Roxy"]);
  var ROXY_REFERENCE_BUCKET_SIZE = 1;
  var ROXY_DISABLED_META_REFERENCES = Object.freeze(/* @__PURE__ */ new Set(["Sunny"]));
  var ROXY_REFERENCE_GAP_FEATURE_MEAN = Object.freeze([
    0.07809006,
    0.29256211,
    -0.02192547,
    0.26793478,
    0.32663043,
    0.04266659,
    0.02789153,
    78517e-8,
    0.14369285,
    -0.51494749
  ]);
  var ROXY_REFERENCE_GAP_FEATURE_SCALE = Object.freeze([
    0.34015787,
    0.32576873,
    2.49325258,
    0.22364344,
    0.29159975,
    0.17146345,
    0.19191325,
    597972e-8,
    0.19899545,
    1.40898167
  ]);
  var ROXY_REFERENCE_GAP_BETA = Object.freeze([
    -0.0060869565,
    0.0605011303,
    -0.1187884725,
    -0.0070736868,
    -0.0590087101,
    0.1468674261,
    0.0562217676,
    -0.1003859899,
    0.1116677492,
    -0.0281818287,
    0.0297534048
  ]);
  var ROXY_REFERENCE_GAP_CORRECTION_SCALE = 0.33;
  function toFeatureNumber(value) {
    const numeric = Number(value);
    return Number.isFinite(numeric) ? numeric : 0;
  }
  function roundedFeature(value) {
    const numeric = Number(value);
    return Number.isFinite(numeric) ? Number(numeric.toFixed(4)) : 0;
  }
  function quantizeFeature(value, step) {
    const numeric = Number(value);
    const size = Number(step);
    if (!Number.isFinite(numeric) || !Number.isFinite(size) || size <= 0) return 0;
    return Number((Math.round(numeric / size) * size).toFixed(4));
  }
  function computeReferenceGapCorrection(referencePredictions, structuralNumeric, baseNumeric, stats) {
    const base = Number(baseNumeric);
    if (!Number.isFinite(base)) return 0;
    const azusaRaw = referencePredictions?.Azusa;
    const danielRaw = referencePredictions?.Daniel;
    const hasAzusa = azusaRaw != null && Number.isFinite(Number(azusaRaw));
    const hasDaniel = danielRaw != null && Number.isFinite(Number(danielRaw));
    if (!hasAzusa && !hasDaniel) return 0;
    const azusa = hasAzusa ? Number(azusaRaw) : base;
    const daniel = hasDaniel ? Number(danielRaw) : base;
    const structural = Number.isFinite(Number(structuralNumeric)) ? Number(structuralNumeric) : base;
    const azusaGap = azusa - base;
    const danielGap = daniel - base;
    const structuralGap = structural - base;
    const chordRate = toFeatureNumber(stats?.chordRate);
    const rotationRate = toFeatureNumber(stats?.rotationRate);
    const sameHandQ10 = toFeatureNumber(stats?.sameHandQ10);
    const avgNpsGate = gate(toFeatureNumber(stats?.avgNps), 12, 24);
    const features = [
      azusaGap,
      danielGap,
      structuralGap,
      Math.abs(azusaGap),
      Math.abs(danielGap),
      azusaGap * chordRate,
      azusaGap * rotationRate,
      azusaGap / (sameHandQ10 + 1),
      danielGap * chordRate,
      structuralGap * avgNpsGate
    ];
    let value = ROXY_REFERENCE_GAP_BETA[0];
    for (let i = 0; i < features.length; i += 1) {
      const scale = ROXY_REFERENCE_GAP_FEATURE_SCALE[i] || 1;
      value += ROXY_REFERENCE_GAP_BETA[i + 1] * ((features[i] - ROXY_REFERENCE_GAP_FEATURE_MEAN[i]) / scale);
    }
    return clamp(value, -0.3, 0.3) * ROXY_REFERENCE_GAP_CORRECTION_SCALE;
  }
  function computeAzusaHighGapLift(referencePredictions, baseNumeric) {
    const base = Number(baseNumeric);
    const azusa = Number(referencePredictions?.Azusa);
    if (!Number.isFinite(base) || !Number.isFinite(azusa)) return 0;
    return 0.05 * gate(azusa - base, 0.35, 0.95);
  }
  function computeAzusaFusion(referencePredictions, finalNumeric) {
    const azusa = Number(referencePredictions?.Azusa);
    const base = Number(finalNumeric);
    if (!Number.isFinite(azusa) || !Number.isFinite(base)) return finalNumeric;
    const fused = base + (azusa - base) * ROXY_AZUSA_FUSION_WEIGHT;
    return Number(fused.toFixed(2));
  }
  function resultNumeric(result) {
    const rawNumeric = result?.numericDifficulty;
    if (rawNumeric !== null && rawNumeric !== void 0 && rawNumeric !== "") {
      const numeric = Number(rawNumeric);
      if (Number.isFinite(numeric)) return numeric;
    }
    return rcLabelToNumeric(result?.estDiff);
  }
  function compactDanielResult(result) {
    if (!result) return null;
    const numeric = result.numericDifficulty;
    const star = Number(result.star);
    if (!Number.isFinite(Number(numeric)) && !Number.isFinite(star)) return null;
    return {
      star: Number.isFinite(star) ? star : Number.NaN,
      lnRatio: Number(result.lnRatio),
      columnCount: Number(result.columnCount),
      estDiff: result.estDiff,
      numericDifficulty: numeric,
      numericDifficultyHint: result.numericDifficultyHint ?? null
    };
  }
  function safeReference(run) {
    try {
      const result = run();
      return result || {
        star: Number.NaN,
        estDiff: "Invalid: Empty reference result",
        numericDifficulty: null
      };
    } catch {
      return {
        star: Number.NaN,
        estDiff: "Invalid: Reference estimator failed",
        numericDifficulty: null
      };
    }
  }
  function stabilizeHighReferencePredictions(predictions, structuralNumeric) {
    const azusa = Number(predictions?.Azusa);
    if (!Number.isFinite(azusa) || azusa < 16.8) return predictions;
    const roxy = Number(predictions?.Roxy);
    const structural = Number(structuralNumeric);
    const finiteHighReferences = ["Azusa", "Sunny", "Daniel"].map((algo) => predictions?.[algo]).filter((value) => value != null && Number.isFinite(Number(value))).map((value) => Number(value)).sort((a, b) => a - b);
    const referenceMedian = finiteHighReferences.length > 0 ? finiteHighReferences[Math.floor(finiteHighReferences.length / 2)] : azusa;
    const support = Math.max(
      Number.isFinite(roxy) ? roxy : Number.NEGATIVE_INFINITY,
      Number.isFinite(structural) ? structural : Number.NEGATIVE_INFINITY
    );
    const fallback = Math.max(
      Number.isFinite(support) ? support : azusa - 0.35,
      azusa - 0.35,
      referenceMedian - 0.1
    );
    const stabilized = { ...predictions };
    for (const algo of ["Sunny", "Daniel"]) {
      const value = stabilized[algo];
      if (value == null || !Number.isFinite(Number(value))) {
        stabilized[algo] = fallback;
      }
    }
    return stabilized;
  }
  function buildReferencePredictions(osuText, options, structuralNumeric, parsed = null) {
    const wantsGraph = options?.withGraph === true;
    const referenceOptions = {
      ...options,
      withGraph: false
    };
    let referenceParser = parsed;
    const ensureReferenceParser = () => {
      if (referenceParser == null) {
        referenceParser = new OsuFileParser(osuText);
        referenceParser.process();
      }
      return referenceParser;
    };
    const precomputedSunnyResult = options?.precomputedSunnyResult || null;
    const precomputedDanielResult = options?.precomputedDanielResult || null;
    const sunnyResult = precomputedSunnyResult && (!wantsGraph || precomputedSunnyResult.graph) ? precomputedSunnyResult : safeReference(() => runSunnyEstimatorFromText(osuText, {
      ...referenceOptions,
      withGraph: wantsGraph
    }, ensureReferenceParser()));
    const danielResult = precomputedDanielResult || safeReference(() => runDanielEstimatorFromText(osuText, referenceOptions, ensureReferenceParser()));
    const azusaResult = safeReference(() => runAzusaEstimatorFromText(osuText, {
      ...referenceOptions,
      withGraph: wantsGraph,
      precomputedSunnyResult: sunnyResult,
      precomputedDanielResult: danielResult
    }, ensureReferenceParser()));
    const predictions = stabilizeHighReferencePredictions({
      Azusa: resultNumeric(azusaResult),
      Sunny: resultNumeric(sunnyResult),
      Daniel: resultNumeric(danielResult),
      Roxy: Number.isFinite(structuralNumeric) ? structuralNumeric : null
    }, structuralNumeric);
    for (const algo of ROXY_DISABLED_META_REFERENCES) {
      predictions[algo] = null;
    }
    return {
      predictions,
      graph: wantsGraph ? azusaResult?.graph || null : null,
      danielResult: options?.includeReferenceResults === true ? compactDanielResult(danielResult) : void 0
    };
  }
  function addMetaFeature(map, name, value) {
    map[name] = toFeatureNumber(value);
  }
  function buildRoxyMetaFeatures(referencePredictions, numericDetails, curve, structuralNumeric) {
    const map = /* @__PURE__ */ Object.create(null);
    const finitePredictions = [];
    const normalizedPredictions = /* @__PURE__ */ Object.create(null);
    const fallbackCandidates = [];
    for (const algo of ROXY_META_ALGOS) {
      const rawValue = referencePredictions[algo];
      const value = Number(rawValue);
      if (rawValue != null && Number.isFinite(value)) {
        fallbackCandidates.push(quantizeFeature(value, ROXY_REFERENCE_BUCKET_SIZE));
      }
    }
    if (fallbackCandidates.length === 0 && Number.isFinite(structuralNumeric)) {
      fallbackCandidates.push(quantizeFeature(structuralNumeric, ROXY_REFERENCE_BUCKET_SIZE));
    }
    fallbackCandidates.sort((a, b) => a - b);
    const fallbackPrediction = fallbackCandidates.length === 0 ? 0 : fallbackCandidates[Math.floor(fallbackCandidates.length / 2)];
    for (const algo of ROXY_META_ALGOS) {
      const value = referencePredictions[algo];
      const hasValue = Number.isFinite(value);
      const normalizedValue = hasValue ? quantizeFeature(value, ROXY_REFERENCE_BUCKET_SIZE) : fallbackPrediction;
      normalizedPredictions[algo] = normalizedValue;
      addMetaFeature(map, `pred_${algo}`, normalizedValue);
      addMetaFeature(map, `has_${algo}`, hasValue ? 1 : 0);
      finitePredictions.push(normalizedValue);
    }
    if (finitePredictions.length === 0) {
      finitePredictions.push(0);
    }
    finitePredictions.sort((a, b) => a - b);
    const predMin = finitePredictions[0];
    const predMax = finitePredictions[finitePredictions.length - 1];
    const predMean = finitePredictions.reduce((sum, value) => sum + value, 0) / finitePredictions.length;
    const predMedian = finitePredictions[Math.floor(finitePredictions.length / 2)];
    addMetaFeature(map, "pred_min", predMin);
    addMetaFeature(map, "pred_max", predMax);
    addMetaFeature(map, "pred_mean", predMean);
    addMetaFeature(map, "pred_median", predMedian);
    addMetaFeature(map, "pred_range", predMax - predMin);
    const pairs = [
      ["Azusa", "Daniel"],
      ["Azusa", "Sunny"],
      ["Azusa", "Roxy"],
      ["Daniel", "Sunny"],
      ["Daniel", "Roxy"],
      ["Sunny", "Roxy"]
    ];
    for (const [left, right] of pairs) {
      const diff = toFeatureNumber(normalizedPredictions[left]) - toFeatureNumber(normalizedPredictions[right]);
      addMetaFeature(map, `diff_${left}_${right}`, diff);
      addMetaFeature(map, `absdiff_${left}_${right}`, Math.abs(diff));
    }
    addMetaFeature(map, "roxy_logRaw", roundedFeature(numericDetails.logRaw));
    addMetaFeature(map, "roxy_rawAgg", roundedFeature(numericDetails.rawAgg));
    addMetaFeature(map, "roxy_preNumeric", roundedFeature(numericDetails.preNumeric));
    addMetaFeature(map, "roxy_rawNumeric", roundedFeature(numericDetails.rawNumeric));
    addMetaFeature(map, "roxy_finalNumeric", roundedFeature(structuralNumeric));
    for (const name of [
      "lowCj",
      "highStream",
      "highCjDamp",
      "courseBreakDamp",
      "courseSustainLift",
      "denseJsLift",
      "denseJsDamp",
      "anchorLift",
      "handBiasLift",
      "total"
    ]) {
      addMetaFeature(map, `corr_${name}`, roundedFeature(numericDetails.corrections[name]));
    }
    for (const stream of ["speed", "handStream", "jack", "chordjack", "tech", "stamina", "course"]) {
      const summary = curve.streamSummaries[stream] || {};
      for (const key of ["aggregate", "q97", "q90", "q75", "q50", "tailMean", "powerMean"]) {
        addMetaFeature(map, `${stream}_${key}`, roundedFeature(summary[key]));
      }
    }
    const stats = curve.stats || {};
    for (const name of [
      "activeDurationSec",
      "breakCount",
      "breakDensity",
      "avgNps",
      "chordRate",
      "threeRate",
      "overlapRate",
      "rotationRate",
      "sameHandQ10",
      "fastJackRate",
      "anchorRate",
      "anchorImbalance",
      "handBias",
      "peakToSustainGap",
      "rows",
      "taps"
    ]) {
      addMetaFeature(map, `stat_${name}`, roundedFeature(stats[name]));
    }
    const avgNps = toFeatureNumber(stats.avgNps);
    const activeDuration = toFeatureNumber(stats.activeDurationSec);
    const chordRate = toFeatureNumber(stats.chordRate);
    const fastJackRate = toFeatureNumber(stats.fastJackRate);
    const overlapRate = toFeatureNumber(stats.overlapRate);
    const rotationRate = toFeatureNumber(stats.rotationRate);
    const sameHandQ10 = toFeatureNumber(stats.sameHandQ10);
    const breakDensity = toFeatureNumber(stats.breakDensity);
    const peakGap = toFeatureNumber(stats.peakToSustainGap);
    addMetaFeature(map, "logAvgNps", Math.log1p(Math.max(0, avgNps)));
    addMetaFeature(map, "logDuration", Math.log1p(Math.max(0, activeDuration)));
    addMetaFeature(map, "chordFast", chordRate * fastJackRate);
    addMetaFeature(map, "chordOverlap", chordRate * overlapRate);
    addMetaFeature(map, "rotationInvQ10", rotationRate / (sameHandQ10 + 1));
    addMetaFeature(map, "breakPeak", breakDensity * peakGap);
    return ROXY_META_FEATURE_NAMES.map((name) => toFeatureNumber(map[name]));
  }
  function computeRoxyMetaNumeric(osuText, options, numericDetails, curve, structuralNumeric, parsed = null) {
    const referenceDetails = buildReferencePredictions(osuText, options, structuralNumeric, parsed);
    const referencePredictions = referenceDetails.predictions;
    const features = buildRoxyMetaFeatures(referencePredictions, numericDetails, curve, structuralNumeric);
    const metaNumeric = evaluateRoxyMetaModel(features);
    return {
      metaNumeric,
      referencePredictions,
      graph: referenceDetails.graph,
      referenceDanielResult: referenceDetails.danielResult
    };
  }
  function streamAggregate(streams, name) {
    const value = streams?.[name];
    if (typeof value === "number") return value;
    return toFeatureNumber(value?.aggregate);
  }
  function computeHighReferenceStructuralFloor(referencePredictions, numericDetails, curve, odCorrection) {
    const azusa = Number(referencePredictions?.Azusa);
    if (!Number.isFinite(azusa) || azusa < 17) return null;
    const hasSunny = referencePredictions?.Sunny != null && Number.isFinite(Number(referencePredictions.Sunny));
    const hasDaniel = referencePredictions?.Daniel != null && Number.isFinite(Number(referencePredictions.Daniel));
    const stats = curve?.stats || {};
    const streams = curve?.streamSummaries || {};
    const avgNps = toFeatureNumber(stats.avgNps);
    const chordRate = toFeatureNumber(stats.chordRate);
    const sameHandQ10 = toFeatureNumber(stats.sameHandQ10);
    if (avgNps < 25 || chordRate < 0.7 || sameHandQ10 > 95) return null;
    const densityGate = gate(avgNps, 27, 38);
    const chordGate = gate(chordRate, 0.78, 0.92);
    const threeGate = gate(toFeatureNumber(stats.threeRate), 0.45, 0.72);
    const jackGate = gate(streamAggregate(streams, "jack"), 17.5, 21.8);
    const chordjackGate = gate(streamAggregate(streams, "chordjack"), 12.4, 15.6);
    const fastHandGate = inverseGate(sameHandQ10, 70, 110);
    const durationGate = gate(toFeatureNumber(stats.activeDurationSec), 50, 100);
    const rawGate = gate(toFeatureNumber(numericDetails?.rawNumeric), 6, 17);
    const pressure = clamp(
      0.2 * densityGate + 0.14 * chordGate + 0.1 * threeGate + 0.2 * jackGate + 0.16 * chordjackGate + 0.14 * fastHandGate + 0.06 * durationGate,
      0,
      1
    );
    const pressureGate = gate(pressure, 0.22, 0.46);
    const azusaGate = gate(azusa, 17, 18);
    const missingReferenceRatio = ((!hasSunny ? 1 : 0) + (!hasDaniel ? 1 : 0)) / 2;
    const missingReferenceBoost = missingReferenceRatio * gate(pressure, 0.25, 0.4) * gate(azusa, 17.5, 18.2);
    const activation = clamp(pressureGate * azusaGate + missingReferenceBoost, 0, 1);
    if (activation <= 0) return null;
    const confidence = pressureGate * gate(azusa, 17, 20);
    const referenceFloor = azusa - (0.45 - 0.25 * confidence);
    const structuralFloor = 16.65 + 1.55 * confidence + 0.35 * rawGate + 0.25 * gate(avgNps, 35, 45);
    const odAdjustment = Math.min(0, Number(odCorrection) || 0) * 0.25;
    const structuralTarget = structuralFloor + odAdjustment;
    const referenceTarget = Math.max(referenceFloor, structuralFloor) + odAdjustment;
    const floor = structuralTarget + (referenceTarget - structuralTarget) * activation;
    return {
      floor: clamp(floor, 16.8, Math.min(18.65, azusa + 0.3)),
      activation,
      missingReferenceBoost,
      pressure,
      confidence,
      referenceFloor,
      structuralFloor,
      referenceTarget
    };
  }
  function runRoxyEstimatorFromText(osuText, options = {}, parsed = null) {
    try {
      if (typeof osuText !== "string" || osuText.trim().length === 0) {
        return buildErrorResult2("EmptyInput", "Beatmap text is empty");
      }
      const speedRate = Number(options.speedRate ?? 1);
      if (!Number.isFinite(speedRate) || speedRate <= 0) {
        return buildErrorResult2("InvalidSpeedRate", "Invalid speed rate");
      }
      const odFlag = normalizeRoxyOdFlag(options);
      const timing = canonicalizeOsuTiming(osuText, speedRate);
      const analysisText = timing.text;
      const analysisSpeedRate = timing.speedRate;
      const effectiveOptions = {
        ...options,
        odFlag,
        speedRate: analysisSpeedRate
      };
      const cvt = normalizeCvtFlag(effectiveOptions.cvtFlag);
      const canShareParsed = parsed != null && speedRate === 1 && cvt !== "HO" && cvt !== "IN";
      let parser;
      if (canShareParsed) {
        parser = parsed;
      } else {
        parser = new OsuFileParser(analysisText);
        parser.process();
        applyConversionFlag(parser, effectiveOptions.cvtFlag);
      }
      const parsedData = parser.getParsedData();
      const odDetails = computeOdDetails(parsedData?.od, odFlag);
      const lnRatio = Number(parsedData.lnRatio) || 0;
      const columnCount2 = Number(parsedData.columnCount) || 0;
      if (parsedData.status === "Fail") {
        return buildErrorResult2("ParseFailed", "Beatmap parse failed", { lnRatio, columnCount: columnCount2 });
      }
      if (parsedData.status === "NotMania") {
        return buildErrorResult2("NotMania", "Beatmap mode is not mania", { lnRatio, columnCount: columnCount2 });
      }
      if (columnCount2 !== 4) {
        return buildErrorResult2("UnsupportedKeys", "Roxy only supports 4K", { lnRatio, columnCount: columnCount2 });
      }
      if (lnRatio > ROXY_CONFIG.rcLnRatioLimit) {
        return buildErrorResult2(
          "UnsupportedLN",
          `Roxy RC scope rejects LN ratio ${(lnRatio * 100).toFixed(1)}%`,
          { lnRatio, columnCount: columnCount2 }
        );
      }
      const { taps, rows } = buildTapRows(parsedData, analysisSpeedRate, ROXY_CONFIG.rowToleranceMs);
      if (taps.length < ROXY_CONFIG.minNotes || rows.length < 2) {
        return buildErrorResult2("TooFewNotes", "Not enough RC tap notes", { lnRatio, columnCount: columnCount2 });
      }
      const tapTimes = taps.map((tap) => tap.t);
      computeNpsRows(rows, tapTimes);
      const activity = computeActivityStats(rows, taps.length);
      const curve = computeRoxyCurve(rows, taps, activity);
      const numericDetails = computeRoxyNumeric(curve);
      const structuralNumeric = Number(numericDetails.numeric.toFixed(2));
      const metaOptions = {
        ...effectiveOptions,
        odFlag: ROXY_OD_NEUTRAL,
        // Perf: when the caller's Sunny is already at the neutral OD and no
        // graph is needed, it is the same numeric input Roxy would compute
        // internally (canonical timing shift is the only difference). Reuse
        // it and let the internal Azusa blend consume it. withGraph=true is
        // excluded because the graph timeline is canonicalized inside Roxy.
        precomputedSunnyResult: options?.precomputedSunnyResult && options.withGraph !== true && options.classicMod !== true && speedRate === 1 && !/IN|HO/i.test(String(options.cvtFlag ?? "")) && odDetails.effective === ROXY_OD_NEUTRAL ? options.precomputedSunnyResult : null
      };
      const referenceParser = !canShareParsed && cvt == null ? parser : null;
      const metaDetails = computeRoxyMetaNumeric(analysisText, metaOptions, numericDetails, curve, structuralNumeric, referenceParser);
      const referenceDanielResult = metaDetails.referenceDanielResult ?? null;
      const metaNumeric = Number(metaDetails.metaNumeric);
      let baseUnguardedNumeric = Number.isFinite(metaNumeric) ? metaNumeric : structuralNumeric;
      const structuralBackstopStrength = Number.isFinite(structuralNumeric) ? gate(structuralNumeric, 12.25, 14) : 0;
      const structuralBackstop = structuralBackstopStrength > 0 ? structuralNumeric - 0.15 : null;
      const structuralBackstopGap = structuralBackstop != null ? structuralBackstop - baseUnguardedNumeric : 0;
      const structuralBackstopApplied = structuralBackstop != null && structuralBackstopGap > 0 && structuralBackstopGap <= 0.35;
      if (structuralBackstopApplied) {
        baseUnguardedNumeric += (structuralBackstop - baseUnguardedNumeric) * structuralBackstopStrength;
      }
      const odCorrection = computeOdCorrection(odDetails, baseUnguardedNumeric);
      let unguardedNumeric = clamp(baseUnguardedNumeric + odCorrection, -2, ROXY_NUMERIC_OUTPUT_MAX);
      const highReferenceFloor = computeHighReferenceStructuralFloor(
        metaDetails.referencePredictions,
        numericDetails,
        curve,
        odCorrection
      );
      if (highReferenceFloor != null) {
        unguardedNumeric = Math.max(unguardedNumeric, highReferenceFloor.floor);
      }
      const referenceGapCorrection = odDetails.flag == null ? computeReferenceGapCorrection(
        metaDetails.referencePredictions,
        structuralNumeric,
        unguardedNumeric,
        curve.stats
      ) : 0;
      unguardedNumeric = clamp(unguardedNumeric + referenceGapCorrection, -2, ROXY_NUMERIC_OUTPUT_MAX);
      const azusaHighGapLift = odDetails.flag == null ? computeAzusaHighGapLift(metaDetails.referencePredictions, unguardedNumeric) : 0;
      unguardedNumeric = clamp(unguardedNumeric + azusaHighGapLift, -2, ROXY_NUMERIC_OUTPUT_MAX);
      let finalNumeric = computeAzusaFusion(
        metaDetails.referencePredictions,
        Number(unguardedNumeric.toFixed(2))
      );
      const mc = options.marathonCorrection;
      if (mc && Number.isFinite(Number(mc.durationS))) {
        const corr = computeMarathonCorrection({
          durationS: mc.durationS,
          ettValues: mc.ettValues ?? null,
          numeric: finalNumeric
        });
        if (corr > 0) {
          finalNumeric = finalNumeric - corr;
        }
      }
      if (finalNumeric < ROXY_SCOPE_MIN) {
        return buildScopeResult(ROXY_SCOPE_MIN_LABEL, "BelowScope", finalNumeric, numericDetails.rawNumeric, {
          lnRatio,
          columnCount: columnCount2,
          notes: taps.length,
          rows: rows.length,
          referenceDanielResult
        });
      }
      if (finalNumeric >= ROXY_SCOPE_MAX) {
        return buildScopeResult(ROXY_SCOPE_MAX_LABEL, "AboveScope", finalNumeric, numericDetails.rawNumeric, {
          lnRatio,
          columnCount: columnCount2,
          notes: taps.length,
          rows: rows.length,
          referenceDanielResult
        });
      }
      const estDiff3 = numericToRoxyRcLabel(finalNumeric);
      return {
        star: Number((3.4 + 0.38 * finalNumeric).toFixed(4)),
        lnRatio,
        columnCount: columnCount2,
        estDiff: estDiff3,
        numericDifficulty: finalNumeric,
        numericDifficultyHint: "roxy-meta-ridge-v3",
        graph: options.withGraph === true ? restoreGraphTimeline(metaDetails.graph, timing, speedRate) : null,
        rawNumericDifficulty: Number(numericDetails.rawNumeric.toFixed(4)),
        debug: {
          notes: taps.length,
          rows: rows.length,
          rawAgg: fmt4(numericDetails.rawAgg),
          logRaw: fmt4(numericDetails.logRaw),
          preNumeric: fmt4(numericDetails.preNumeric),
          rawNumeric: fmt4(numericDetails.rawNumeric),
          structuralNumeric: fmt4(structuralNumeric),
          metaNumeric: fmt4(metaNumeric),
          baseUnguardedNumeric: fmt4(baseUnguardedNumeric),
          structuralBackstop: {
            applied: structuralBackstopApplied,
            floor: fmt4(structuralBackstop),
            strength: fmt4(structuralBackstopStrength)
          },
          unguardedNumeric: fmt4(unguardedNumeric),
          finalNumeric: fmt4(finalNumeric),
          highReferenceStructuralFloor: highReferenceFloor == null ? null : Object.fromEntries(
            Object.entries(highReferenceFloor).map(([key, value]) => [key, fmt4(value)])
          ),
          od: {
            flag: odDetails.flag,
            base: fmt4(odDetails.base),
            neutral: fmt4(odDetails.neutral),
            effective: fmt4(odDetails.effective),
            baseWindow: fmt4(odDetails.baseWindow),
            effectiveWindow: fmt4(odDetails.effectiveWindow),
            pressureRatio: fmt4(odDetails.pressureRatio),
            correction: fmt4(odCorrection)
          },
          referenceGapCorrection: fmt4(referenceGapCorrection),
          azusaHighGapLift: fmt4(azusaHighGapLift),
          speedRateMode: {
            mode: "time-scale-only",
            speedRate: fmt4(speedRate),
            analysisSpeedRate: fmt4(analysisSpeedRate),
            canonicalFirstObjectMs: ROXY_CANONICAL_FIRST_OBJECT_MS,
            originalFirstObjectMs: fmt4(timing.firstTime),
            canonicalized: timing.applied
          },
          meta: {
            featureCount: ROXY_META_FEATURE_NAMES.length,
            references: Object.fromEntries(Object.entries(metaDetails.referencePredictions).map(([key, value]) => [key, fmt4(value)])),
            ...referenceDanielResult ? { referenceDanielResult } : {}
          },
          stats: Object.fromEntries(Object.entries(curve.stats).map(([key, value]) => [key, Array.isArray(value) ? value : fmt4(value)])),
          corrections: Object.fromEntries(Object.entries(numericDetails.corrections).map(([key, value]) => [key, fmt4(value)])),
          streams: Object.fromEntries(Object.entries(curve.streamSummaries).map(([key, value]) => [
            key,
            Object.fromEntries(Object.entries(value).map(([innerKey, innerValue]) => [innerKey, fmt4(innerValue)]))
          ]))
        }
      };
    } catch (error) {
      return buildErrorResult2("RoxyError", error?.message || "Roxy estimator failed");
    }
  }

  // build/mma/ManiaMapAnalyser by Leo_Black/js/estimator/xdc1Estimator.js
  var WINDOW_MS = 500;
  var LN_TAP_MS = 80;
  var clamp4 = (value, min, max) => Math.max(min, Math.min(max, value));
  function zeros(size) {
    return new Float64Array(size);
  }
  function lowerBound(sorted, value) {
    let lo = 0;
    let hi = sorted.length;
    while (lo < hi) {
      const mid = lo + hi >> 1;
      if (sorted[mid] < value) lo = mid + 1;
      else hi = mid;
    }
    return lo;
  }
  function upperBound(sorted, value) {
    let lo = 0;
    let hi = sorted.length;
    while (lo < hi) {
      const mid = lo + hi >> 1;
      if (sorted[mid] <= value) lo = mid + 1;
      else hi = mid;
    }
    return lo;
  }
  function hitWindowUnit() {
    const x = 0.3 * Math.sqrt((64.5 - Math.ceil(9 * 3)) / 500);
    return Math.min(x, 0.6 * (x - 0.09) + 0.09);
  }
  function windowIntegral(x, f, window, scale = 1) {
    const n = x.length;
    const out = zeros(n);
    if (n < 2) return out;
    const prefix = zeros(n);
    for (let i = 1; i < n; i += 1) prefix[i] = prefix[i - 1] + f[i - 1] * (x[i] - x[i - 1]);
    let ca = 0;
    let cb = 0;
    for (let i = 0; i < n; i += 1) {
      const a = clamp4(x[i] - window, x[0], x[n - 1]);
      const b = clamp4(x[i] + window, x[0], x[n - 1]);
      while (ca < n && x[ca] < a) ca += 1;
      while (cb < n && x[cb] < b) cb += 1;
      const ia = ca ? ca - 1 : 0;
      const ib = cb ? cb - 1 : 0;
      const integral = prefix[ib] + f[ib] * (b - x[ib]) - (prefix[ia] + f[ia] * (a - x[ia]));
      out[i] = scale * integral;
    }
    return out;
  }
  function windowSum(x, f, window, scale) {
    return windowIntegral(x, f, window, scale);
  }
  function windowIntegrals(x, fs, window, scales) {
    const n = x.length;
    const count = fs.length;
    const outs = new Array(count);
    for (let j = 0; j < count; j += 1) outs[j] = zeros(n);
    if (n < 2) return outs;
    const prefixes = new Array(count);
    for (let j = 0; j < count; j += 1) {
      const prefix = zeros(n);
      const f = fs[j];
      for (let i = 1; i < n; i += 1) prefix[i] = prefix[i - 1] + f[i - 1] * (x[i] - x[i - 1]);
      prefixes[j] = prefix;
    }
    let ca = 0;
    let cb = 0;
    for (let i = 0; i < n; i += 1) {
      const a = clamp4(x[i] - window, x[0], x[n - 1]);
      const b = clamp4(x[i] + window, x[0], x[n - 1]);
      while (ca < n && x[ca] < a) ca += 1;
      while (cb < n && x[cb] < b) cb += 1;
      const ia = ca ? ca - 1 : 0;
      const ib = cb ? cb - 1 : 0;
      for (let j = 0; j < count; j += 1) {
        const prefix = prefixes[j];
        const f = fs[j];
        const integral = prefix[ib] + f[ib] * (b - x[ib]) - (prefix[ia] + f[ia] * (a - x[ia]));
        outs[j][i] = scales[j] * integral;
      }
    }
    return outs;
  }
  function windowAverages(x, fs, window) {
    const n = x.length;
    const count = fs.length;
    const outs = new Array(count);
    for (let j = 0; j < count; j += 1) outs[j] = zeros(n);
    if (n < 2) return outs;
    const prefixes = new Array(count);
    for (let j = 0; j < count; j += 1) {
      const prefix = zeros(n);
      const f = fs[j];
      for (let i = 1; i < n; i += 1) prefix[i] = prefix[i - 1] + f[i - 1] * (x[i] - x[i - 1]);
      prefixes[j] = prefix;
    }
    let ca = 0;
    let cb = 0;
    for (let i = 0; i < n; i += 1) {
      const a = clamp4(x[i] - window, x[0], x[n - 1]);
      const b = clamp4(x[i] + window, x[0], x[n - 1]);
      while (ca < n && x[ca] < a) ca += 1;
      while (cb < n && x[cb] < b) cb += 1;
      const ia = ca ? ca - 1 : 0;
      const ib = cb ? cb - 1 : 0;
      const span = b - a;
      for (let j = 0; j < count; j += 1) {
        const prefix = prefixes[j];
        const f = fs[j];
        const integral = prefix[ib] + f[ib] * (b - x[ib]) - (prefix[ia] + f[ia] * (a - x[ia]));
        outs[j][i] = span > 0 ? integral / span : 0;
      }
    }
    return outs;
  }
  function windowAvg(x, f, window) {
    const n = x.length;
    const out = zeros(n);
    if (n < 2) return out;
    const prefix = zeros(n);
    for (let i = 1; i < n; i += 1) prefix[i] = prefix[i - 1] + f[i - 1] * (x[i] - x[i - 1]);
    let ca = 0;
    let cb = 0;
    for (let i = 0; i < n; i += 1) {
      const a = clamp4(x[i] - window, x[0], x[n - 1]);
      const b = clamp4(x[i] + window, x[0], x[n - 1]);
      while (ca < n && x[ca] < a) ca += 1;
      while (cb < n && x[cb] < b) cb += 1;
      const ia = ca ? ca - 1 : 0;
      const ib = cb ? cb - 1 : 0;
      const integral = prefix[ib] + f[ib] * (b - x[ib]) - (prefix[ia] + f[ia] * (a - x[ia]));
      const span = b - a;
      out[i] = span > 0 ? integral / span : 0;
    }
    return out;
  }
  function addSpan(f, grid, t0, t1, val) {
    if (grid.length < 2 || t1 <= t0) return;
    let q = upperBound(grid, t0);
    if (q > 0) q -= 1;
    for (; q + 1 < grid.length && grid[q] < t1; q += 1) {
      const lo = Math.max(t0, grid[q]);
      const hi = Math.min(t1, grid[q + 1]);
      if (hi > lo) f[q] += val * (hi - lo) / (grid[q + 1] - grid[q]);
    }
  }
  function headTimes(notes) {
    const out = new Array(notes.length);
    for (let i = 0; i < notes.length; i += 1) out[i] = notes[i].h;
    return out;
  }
  function columnCount(mask) {
    return (mask & 1) + (mask >> 1 & 1) + (mask >> 2 & 1) + (mask >> 3 & 1);
  }
  function buildRows(notes) {
    const rows = [];
    for (const note of notes) {
      if (rows.length === 0 || rows[rows.length - 1].t !== note.h) {
        rows.push({ t: note.h, mask: 0, size: 0 });
      }
      const row = rows[rows.length - 1];
      row.mask |= 1 << note.k;
      row.size = columnCount(row.mask);
    }
    return rows;
  }
  var TECH_WINDOW_MS = 244.92;
  var TECH_SCALE = 1e-3;
  var MOTION_X_COEF = 0.39104;
  var MOTION_W = 5.7561;
  var MOTION_REPEAT_W = 0.55187;
  var FINGER_MIX_P = 2.3762;
  var FLAM_MS = 11.247;
  var FINGER_JACK_CRIT_MS = 218.21;
  var JACK_FLOOR_MS = 35.809;
  var MINIJACK_MS = 72.836;
  var LN_HOLD_OCC = 0.754;
  var ALT_CRIT_MS = 21.197;
  var WRIST_W = 3.3377;
  var WRIST_CHORD_W = 0.81919;
  var WRIST_GAP_POW = 2.6413;
  var WRIST_GAP_PIVOT_MS = 100;
  var STROKE_CAP_MS = 1e3;
  var STROKE_TIE_FRAC = 0.125;
  var CHORD_PHASE = 0.26009;
  var ANCHOR_RUN_LO = 16;
  var ANCHOR_RUN_HI = 48;
  var MANIP_TOL_MS = 76.009;
  var MANIP_TOL_POW = 2.6;
  var MANIP_WINDOW = 12;
  var MANIP_PERIOD_MAX = 12;
  var MANIP_PERIOD_COST = 0.02;
  var MANIP_PACE = 0.25;
  var MANIP_PACE_FLOOR_MS = 4;
  var MANIP_FLAM_MS = 10;
  var MANIP_CONS_LO = 0.15;
  var MANIP_CONS_HI = 0.75;
  var WRIST_BLEND_MS = 64.443;
  var JITTER_ONSET_MS = 95;
  var JITTER_POW = 1.5;
  var JITTER_REP_LO = 3;
  var JITTER_REP_HI = 7;
  function softenGap(gapMs) {
    return Math.sqrt(gapMs * gapMs + FLAM_MS * FLAM_MS);
  }
  function gapRate(deltaMs, xTerm) {
    const d = 1e-3 * deltaMs;
    return d > 0 ? 1 / d * (1 / (d + xTerm)) : 0;
  }
  function techSum(grid, f) {
    return windowSum(grid, f, TECH_WINDOW_MS, TECH_SCALE);
  }
  function smoothstep01(u) {
    const t = clamp4(u, 0, 1);
    return t * t * (3 - 2 * t);
  }
  function minijackGaps(times) {
    const count = times.length > 1 ? times.length - 1 : 0;
    const gaps = zeros(count);
    for (let i = 0; i < count; i += 1) gaps[i] = times[i + 1] - times[i];
    const out = gaps.slice();
    for (let i = 0; i < count; i += 1) {
      if (gaps[i] >= MINIJACK_MS) continue;
      const before = i > 0 ? Math.max(0.5 * (gaps[i - 1] - gaps[i]), 0) : MINIJACK_MS;
      const after = i + 1 < count ? Math.max(0.5 * (gaps[i + 1] - gaps[i]), 0) : MINIJACK_MS;
      out[i] = Math.min(gaps[i] + before + after, MINIJACK_MS);
    }
    return out;
  }
  function repeatCost(handNotes, grid) {
    const fingerTimes = [[], []];
    for (const note of handNotes) fingerTimes[note.f].push(note.t);
    const softGaps = [minijackGaps(fingerTimes[0]), minijackGaps(fingerTimes[1])];
    const index = [0, 0];
    const rate = zeros(grid.length);
    const last = [-1, -1];
    const freeAt = [0, 0];
    for (const note of handNotes) {
      const f = note.f;
      const l = last[f];
      if (l >= 0 && note.t > l) {
        const raw = softGaps[f][index[f] - 1];
        const gap = softenGap(raw - Math.min(LN_HOLD_OCC * freeAt[f], raw - 1));
        const c = FINGER_JACK_CRIT_MS / Math.sqrt(gap * gap + JACK_FLOOR_MS * JACK_FLOOR_MS);
        const pen = c * c;
        addSpan(rate, grid, l, note.t, (1 + pen) * gapRate(gap, 0) * raw / (note.t - l));
      }
      index[f] += 1;
      last[f] = note.t;
      freeAt[f] = note.tail >= note.t ? Math.max(note.tail - note.t - LN_TAP_MS, 0) : 0;
    }
    return techSum(grid, rate);
  }
  function motionCost(x, handNotes, grid) {
    const times = [];
    const masks = [];
    for (const note of handNotes) {
      if (times.length > 0 && times[times.length - 1] === note.t) {
        masks[masks.length - 1] |= 1 << note.f;
        continue;
      }
      times.push(note.t);
      masks.push(1 << note.f);
    }
    const xt = MOTION_X_COEF * Math.pow(x, 0.25);
    const rate = zeros(grid.length);
    for (let i = 0; i + 1 < times.length; i += 1) {
      const gap = softenGap(times[i + 1] - times[i]);
      let w;
      if (masks[i + 1] === 3) w = 1;
      else if ((masks[i + 1] & masks[i]) !== 0) w = MOTION_REPEAT_W;
      else w = 1 + ALT_CRIT_MS / gap * (ALT_CRIT_MS / gap);
      addSpan(rate, grid, times[i], times[i + 1], w * gapRate(gap, xt));
    }
    return techSum(grid, rate);
  }
  function fingerMix(jack, motion) {
    const a = jack;
    const b = MOTION_W * motion;
    const hi = Math.max(a, b);
    if (hi <= 0) return 0;
    return hi * Math.pow(1 + Math.pow(Math.min(a, b) / hi, FINGER_MIX_P), 1 / FINGER_MIX_P);
  }
  function groupStrokes(handNotes) {
    const fingerTimes = [[], []];
    for (let i = 0; i < handNotes.length; i += 1) {
      const note = handNotes[i];
      const chord = i > 0 && handNotes[i - 1].t === note.t || i + 1 < handNotes.length && handNotes[i + 1].t === note.t;
      if (!chord) fingerTimes[note.f].push(note.t);
    }
    const strokes = { t: [], width: [], size: [], mask: [], lead: [], first: [] };
    for (let i = 0; i < handNotes.length; ) {
      let j = i + 1;
      if (j < handNotes.length && handNotes[j].f !== handNotes[i].f && handNotes[j].t - handNotes[i].t <= STROKE_CAP_MS && !(j + 1 < handNotes.length && handNotes[j + 1].f === handNotes[i].f && handNotes[j + 1].t - handNotes[j].t < (handNotes[j].t - handNotes[i].t) * (1 - STROKE_TIE_FRAC))) {
        j += 1;
      }
      strokes.t.push(0.5 * (handNotes[i].t + handNotes[j - 1].t));
      let width = handNotes[j - 1].t - handNotes[i].t;
      if (j - i === 1) {
        const other = fingerTimes[1 - handNotes[i].f];
        let d = STROKE_CAP_MS;
        const q = lowerBound(other, handNotes[i].t);
        if (q < other.length) d = Math.min(d, other[q] - handNotes[i].t);
        if (q > 0) d = Math.min(d, handNotes[i].t - other[q - 1]);
        width = d < STROKE_CAP_MS ? d : 0;
      }
      strokes.width.push(width);
      strokes.size.push(j - i);
      strokes.lead.push(handNotes[i].f);
      strokes.first.push(i);
      let mask = 0;
      for (let q = i; q < j; q += 1) mask |= 1 << handNotes[q].f;
      strokes.mask.push(mask);
      i = j;
    }
    return strokes;
  }
  function noteConsistencyAll(noteTimes, noteColumns) {
    const n = noteTimes.length;
    const out = new Float64Array(n);
    const terms = new Float64Array(n);
    for (let p = 1; p <= MANIP_PERIOD_MAX; p += 1) {
      const lastTermQ = n - p - 2;
      for (let q = 0; q <= lastTermQ; q += 1) {
        if (noteColumns[q] !== noteColumns[q + p] || noteColumns[q + 1] !== noteColumns[q + p + 1]) {
          terms[q] = 1;
          continue;
        }
        const g1 = noteTimes[q + 1] - noteTimes[q];
        const g2 = noteTimes[q + p + 1] - noteTimes[q + p];
        const med = 0.5 * (g1 + g2);
        const tol = Math.sqrt(MANIP_PACE * med * MANIP_PACE * med + MANIP_PACE_FLOOR_MS * MANIP_PACE_FLOOR_MS);
        terms[q] = smoothstep01(Math.abs(g1 - g2) / tol);
      }
      const periodCost = MANIP_PERIOD_COST * (p - 1);
      for (let i = 0; i < n; i += 1) {
        const a = i >= MANIP_WINDOW ? i - MANIP_WINDOW : 0;
        const b = Math.min(n, i + MANIP_WINDOW + 1);
        if (b < a + p + 4) continue;
        const lastQ = b - p - 2;
        let miss = 0;
        for (let q = a; q <= lastQ; q += 1) {
          miss += terms[q];
        }
        const count = lastQ + 1 - a;
        const value = 1 - miss / count - periodCost;
        if (value > out[i]) out[i] = value;
      }
    }
    return out;
  }
  function strokeConsistency(handNotesByHand, strokesByHand) {
    const all = [];
    const left = handNotesByHand[0];
    const right = handNotesByHand[1];
    let li = 0;
    let ri = 0;
    while (li < left.length && ri < right.length) {
      if (left[li].t <= right[ri].t) {
        all.push({ t: left[li].t, c: left[li].f, h: 0, q: li });
        li += 1;
      } else {
        all.push({ t: right[ri].t, c: 2 + right[ri].f, h: 1, q: ri });
        ri += 1;
      }
    }
    while (li < left.length) {
      all.push({ t: left[li].t, c: left[li].f, h: 0, q: li });
      li += 1;
    }
    while (ri < right.length) {
      all.push({ t: right[ri].t, c: 2 + right[ri].f, h: 1, q: ri });
      ri += 1;
    }
    for (let e = 0; e < all.length; ) {
      let f = e + 1;
      while (f < all.length && all[f].t - all[e].t <= MANIP_FLAM_MS) {
        all[f].t = all[e].t;
        f += 1;
      }
      const group = all.slice(e, f).sort((a, b) => a.c - b.c);
      for (let k = 0; k < group.length; k += 1) all[e + k] = group[k];
      e = f;
    }
    const noteTimes = all.map((event) => event.t);
    const noteColumns = all.map((event) => event.c);
    const consistency = noteConsistencyAll(noteTimes, noteColumns);
    const per = [zeros(handNotesByHand[0].length), zeros(handNotesByHand[1].length)];
    for (let e = 0; e < all.length; e += 1) {
      per[all[e].h][all[e].q] = consistency[e];
    }
    const out = [];
    for (let h = 0; h < 2; h += 1) {
      const strokes = strokesByHand[h];
      const values = zeros(strokes.t.length);
      for (let k = 0; k < values.length; k += 1) {
        let sum = 0;
        for (let q = 0; q < strokes.size[k]; q += 1) {
          sum += per[h][strokes.first[k] + q];
        }
        values[k] = sum / strokes.size[k];
      }
      out.push(values);
    }
    return out;
  }
  function wristCost(handNotes, strokes, consistency, otherTimes, grid) {
    const n = strokes.t.length;
    const chord = zeros(n);
    const manip = zeros(n);
    const merged = zeros(n);
    const strike = zeros(n);
    for (let k = 0; k < n; k += 1) {
      let period = 0;
      if (k > 0) period = Math.max(period, strokes.t[k] - strokes.t[k - 1]);
      if (k + 1 < n) period = Math.max(period, strokes.t[k + 1] - strokes.t[k]);
      const phase = strokes.width[k] <= 0 ? 0 : period > 0 ? strokes.width[k] / period : 1;
      const near = 1 - smoothstep01(phase / CHORD_PHASE);
      const pair = strokes.size[k] === 2 && strokes.width[k] > 0;
      chord[k] = pair ? 0 : near;
      const lo = strokes.t[k] - 0.5 * strokes.width[k];
      const hi = strokes.t[k] + 0.5 * strokes.width[k];
      const q = lowerBound(otherTimes, lo);
      const across = q < otherTimes.length && otherTimes[q] > lo && otherTimes[q] < hi;
      manip[k] = pair && !across ? 1 - (1 - near) * (1 - smoothstep01((consistency[k] - MANIP_CONS_LO) / (MANIP_CONS_HI - MANIP_CONS_LO))) : 0;
      merged[k] = 1 - (1 - chord[k]) * (1 - manip[k]);
      strike[k] = strokes.size[k] === 1 ? 1 : smoothstep01((merged[k] - 0.2) / 0.6);
    }
    const run = zeros(n);
    for (let f = 1; f <= 2; f <<= 1) {
      const forward = zeros(n);
      const backward = zeros(n);
      for (let k = 0; k < n; k += 1) {
        if (strokes.mask[k] & f) {
          forward[k] = strike[k] * (1 + (k > 0 && strokes.mask[k - 1] & f ? forward[k - 1] : 0));
        }
      }
      for (let k = n - 1; k >= 0; k -= 1) {
        if (strokes.mask[k] & f) {
          backward[k] = strike[k] * (1 + (k + 1 < n && strokes.mask[k + 1] & f ? backward[k + 1] : 0));
        }
      }
      for (let k = 0; k < n; k += 1) {
        if (strokes.mask[k] & f) {
          run[k] = Math.max(run[k], forward[k] + backward[k] - strike[k]);
        }
      }
    }
    const rep = new Array(n).fill(1);
    {
      const rowTimesList = [];
      const rowMasks = [];
      const rowOf = zeros(handNotes.length);
      for (let q = 0; q < handNotes.length; q += 1) {
        if (rowTimesList.length === 0 || handNotes[q].t !== rowTimesList[rowTimesList.length - 1]) {
          rowTimesList.push(handNotes[q].t);
          rowMasks.push(0);
        }
        rowMasks[rowMasks.length - 1] |= 1 << handNotes[q].f;
        rowOf[q] = rowTimesList.length - 1;
      }
      const nr = rowTimesList.length;
      const jacked = new Array(nr).fill(false);
      for (let k = 0; k < nr; k += 1) {
        jacked[k] = k > 0 && rowMasks[k - 1] === rowMasks[k] || k + 1 < nr && rowMasks[k + 1] === rowMasks[k];
      }
      const pace = (g1, g2) => 1 - smoothstep01(
        Math.max(g1, g2) / Math.max(Math.min(g1, g2), 1) - 2
      );
      const same = zeros(nr);
      for (let k = 1; k < nr; k += 1) {
        if (rowMasks[k] === rowMasks[k - 1] || jacked[k] && jacked[k - 1] && rowMasks[k] !== 3 && rowMasks[k - 1] !== 3) {
          same[k] = pace(
            k >= 2 ? rowTimesList[k - 1] - rowTimesList[k - 2] : rowTimesList[k] - rowTimesList[k - 1],
            rowTimesList[k] - rowTimesList[k - 1]
          );
        }
      }
      const forward = zeros(nr);
      const backward = zeros(nr);
      for (let k = 1; k < nr; k += 1) forward[k] = same[k] * (1 + forward[k - 1]);
      for (let k = nr - 1; k >= 1; k -= 1) backward[k - 1] = same[k] * (1 + backward[k]);
      const strokeSame = zeros(n);
      for (let k = 1; k < n; k += 1) {
        if (strokes.mask[k] === strokes.mask[k - 1]) {
          strokeSame[k] = pace(
            k >= 2 ? strokes.t[k - 1] - strokes.t[k - 2] : strokes.t[k] - strokes.t[k - 1],
            strokes.t[k] - strokes.t[k - 1]
          );
        }
      }
      const strokeForward = zeros(n);
      const strokeBackward = zeros(n);
      for (let k = 1; k < n; k += 1) strokeForward[k] = strokeSame[k] * (1 + strokeForward[k - 1]);
      for (let k = n - 1; k >= 1; k -= 1) strokeBackward[k - 1] = strokeSame[k] * (1 + strokeBackward[k]);
      for (let k = 0; k < n; k += 1) {
        const r = rowOf[strokes.first[k]];
        rep[k] = 1 + Math.max(forward[r] + backward[r], strokeForward[k] + strokeBackward[k]);
      }
    }
    const rate = zeros(grid.length);
    const rateManip = zeros(grid.length);
    const able = zeros(grid.length);
    const manipCurve = zeros(grid.length);
    const jitterWeight = zeros(grid.length);
    for (let i = 0; i + 1 < n; i += 1) {
      const gap = strokes.t[i + 1] - strokes.t[i];
      const r = (strokes.mask[i + 1] & strokes.mask[i]) !== 0 ? smoothstep01((run[i] - ANCHOR_RUN_LO) / (ANCHOR_RUN_HI - ANCHOR_RUN_LO)) : 0;
      const a = 1 - (1 - chord[i]) * (1 - r);
      addSpan(able, grid, strokes.t[i], strokes.t[i + 1], a);
      addSpan(manipCurve, grid, strokes.t[i], strokes.t[i + 1], manip[i]);
      const j = smoothstep01((rep[i] - JITTER_REP_LO) / (JITTER_REP_HI - JITTER_REP_LO));
      const share = gap > 0 && gap < JITTER_ONSET_MS ? Math.pow(gap / JITTER_ONSET_MS, JITTER_POW) : 1;
      addSpan(jitterWeight, grid, strokes.t[i], strokes.t[i + 1], j * Math.min(1, (1 - share) / 0.1));
      const load = 1 + WRIST_CHORD_W * (strokes.size[i + 1] - 1);
      const off = strokes.size[i + 1] === 2 ? strokes.width[i + 1] / MANIP_TOL_MS : 0;
      const c = load * gapRate(gap, 0) * (gap > 0 ? Math.pow(WRIST_GAP_PIVOT_MS / gap, WRIST_GAP_POW - 2) : 1) * (1 - j * (1 - share));
      addSpan(rate, grid, strokes.t[i], strokes.t[i + 1], c);
      addSpan(rateManip, grid, strokes.t[i], strokes.t[i + 1], c * (1 + Math.pow(off, MANIP_TOL_POW)));
    }
    const [rateSum, rateManipSum] = windowIntegrals(
      grid,
      [rate, rateManip],
      TECH_WINDOW_MS,
      [TECH_SCALE, TECH_SCALE]
    );
    const cost = rateSum.map((value) => value * WRIST_W);
    const costManip = rateManipSum.map((value) => value * WRIST_W);
    const [ableAvg, manipAvg, jitwAvg] = windowAverages(
      grid,
      [able, manipCurve, jitterWeight],
      WRIST_BLEND_MS
    );
    return {
      cost,
      costManip,
      able: ableAvg,
      manip: manipAvg,
      jitw: jitwAvg
    };
  }
  function handCost(finger, wrist, index) {
    const w = clamp4(wrist.able[index], 0, 1);
    const m = clamp4(wrist.manip[index], 0, 1);
    const h = (1 - w) * ((1 - m) * finger + m * Math.min(finger, wrist.costManip[index])) + w * wrist.cost[index];
    const j = clamp4(wrist.jitw[index], 0, 1);
    return (1 - j) * h + j * Math.min(h, wrist.costManip[index]);
  }
  function techniqueStrain(x, byColumn, grid) {
    const handNotes = [[], []];
    const strokes = [null, null];
    for (let h = 0; h < 2; h += 1) {
      const list = handNotes[h];
      const left = byColumn[2 * h];
      const right = byColumn[2 * h + 1];
      let li = 0;
      let ri = 0;
      while (li < left.length && ri < right.length) {
        if (left[li].h <= right[ri].h) {
          list.push({ t: left[li].h, f: 0, tail: left[li].t });
          li += 1;
        } else {
          list.push({ t: right[ri].h, f: 1, tail: right[ri].t });
          ri += 1;
        }
      }
      while (li < left.length) {
        list.push({ t: left[li].h, f: 0, tail: left[li].t });
        li += 1;
      }
      while (ri < right.length) {
        list.push({ t: right[ri].h, f: 1, tail: right[ri].t });
        ri += 1;
      }
      strokes[h] = groupStrokes(list);
    }
    const consistency = strokeConsistency(handNotes, strokes);
    const out = [[], []];
    const able = [[], []];
    for (let h = 0; h < 2; h += 1) {
      const notes = handNotes[h];
      const jack = repeatCost(notes, grid);
      const motion = motionCost(x, notes, grid);
      const other = handNotes[1 - h].map((note) => note.t);
      const wrist = wristCost(notes, strokes[h], consistency[h], other, grid);
      out[h] = zeros(grid.length);
      able[h] = zeros(grid.length);
      for (let i = 0; i < grid.length; i += 1) {
        out[h][i] = handCost(fingerMix(jack[i], motion[i]), wrist, i);
        const w = clamp4(wrist.able[i], 0, 1);
        const m = clamp4(wrist.manip[i], 0, 1);
        able[h][i] = w + (1 - w) * m;
      }
    }
    return { strain: out, able };
  }
  var STAMINA_GAIN = 2.2908;
  var STAMINA_PROP = 0.90996;
  var STAMINA_CAP = 1.6526;
  var STAMINA_TANK = 50.918;
  var STAMINA_REFILL_REST_MS = 5e3;
  var STAMINA_REFILL_LEVEL_MS = 15e3;
  var STAM_INTERVAL_MS = 500;
  var STAMINA_DURABILITY = 0.029925;
  var STAMINA_LEVEL_POW = 5;
  var STAMINA_EASY = 0.17545;
  var STAMINA_EASY_WINDOW_MS = 4e3;
  function mapLevel(grid, strain, weight) {
    const n = strain[0].length;
    const both = zeros(n);
    for (let i = 0; i < n; i += 1) both[i] = 0.5 * (strain[0][i] + strain[1][i]);
    const g = windowAvg(grid, both, STAMINA_EASY_WINDOW_MS);
    let acc = 0;
    let totalWeight = 0;
    for (let h = 0; h < 2; h += 1) {
      for (let i = 0; i < n; i += 1) {
        if (!(g[i] > 0)) continue;
        const wd = Math.pow(g[i], STAMINA_LEVEL_POW) * weight[h][i];
        acc += wd * g[i];
        totalWeight += wd;
      }
    }
    if (totalWeight <= 0 || acc <= 0) return 0;
    const easy = STAMINA_EASY * acc / totalWeight;
    let acc5 = 0;
    let weight5 = 0;
    for (let h = 0; h < 2; h += 1) {
      for (let i = 0; i < n; i += 1) {
        if (g[i] < easy) continue;
        const d = strain[h][i];
        const d2 = d * d;
        acc5 += d2 * d2 * d * weight[h][i];
        weight5 += weight[h][i];
      }
    }
    if (weight5 <= 0 || acc5 <= 0) return 0;
    return Math.pow(acc5 / weight5, 0.2);
  }
  function runTank(grid, strain, level) {
    const modCurve = new Array(strain.length).fill(1);
    let tank = 1;
    let prev = 0;
    let work = 0;
    for (let i = 0; i < strain.length; i += 1) {
      const step = i === 0 ? 0 : (grid[i] - grid[i - 1]) / STAM_INTERVAL_MS;
      const average = 0.5 * (prev + strain[i]);
      prev = strain[i];
      const rel = average / level;
      if (rel > 1) {
        tank -= (rel - 1) * step / STAMINA_TANK;
      } else {
        const tau = STAMINA_REFILL_REST_MS + STAMINA_REFILL_LEVEL_MS * rel * rel;
        tank += (1 - tank) * (1 - Math.exp(-step * STAM_INTERVAL_MS / tau));
      }
      tank = Math.max(tank, 0);
      work += rel * step * STAM_INTERVAL_MS / 6e4;
      modCurve[i] = (1 + (STAMINA_CAP - 1) * (1 - tank)) * (1 + STAMINA_DURABILITY * Math.sqrt(work));
    }
    return modCurve;
  }
  function applyStamina(grid, strain, weight) {
    const level = STAMINA_PROP * mapLevel(grid, strain, weight);
    if (!(level > 0)) return;
    for (let h = 0; h < 2; h += 1) {
      const mod = runTank(grid, strain[h], level);
      for (let i = 0; i < mod.length; i += 1) {
        strain[h][i] *= Math.max(0, 1 + STAMINA_GAIN * (mod[i] - 1));
      }
    }
  }
  var HAND_P_SYNC = 6.1324;
  var HAND_P_ALT = 2.526;
  var SWITCH_MIX = 0.16864;
  var SWITCH_WINDOW_MS = 500;
  function handSync(able, rows, grid) {
    const sync = zeros(able[0].length);
    const switchCurve = zeros(grid.length);
    const points = [];
    const changes = [];
    for (let r = 1; r < rows.length; r += 1) {
      const a = rows[r - 1].mask;
      const b = rows[r].mask;
      if (rows[r - 1].size !== 1 || rows[r].size !== 1) continue;
      points.push(rows[r].t);
      changes.push((a & 3) !== 0 !== ((b & 3) !== 0) ? 1 : 0);
    }
    const cumulative = zeros(changes.length + 1);
    for (let k = 0; k < changes.length; k += 1) cumulative[k + 1] = cumulative[k] + changes[k];
    let lo = 0;
    let hi = 0;
    for (let i = 0; i < grid.length; i += 1) {
      while (lo < points.length && points[lo] < grid[i] - SWITCH_WINDOW_MS) lo += 1;
      while (hi < points.length && points[hi] <= grid[i] + SWITCH_WINDOW_MS) hi += 1;
      switchCurve[i] = hi > lo ? (cumulative[hi] - cumulative[lo]) / (hi - lo) : 0;
    }
    for (let i = 0; i < sync.length; i += 1) {
      const a = clamp4(0.5 * (able[0][i] + able[1][i]), 0, 1);
      sync[i] = clamp4((1 - SWITCH_MIX) * a + SWITCH_MIX * (1 - switchCurve[i]), 0, 1);
    }
    return sync;
  }
  function combineHands(strain, sync) {
    const out = zeros(strain[0].length);
    for (let i = 0; i < out.length; i += 1) {
      const a = Math.max(strain[0][i], 0);
      const b = Math.max(strain[1][i], 0);
      const hi = Math.max(a, b);
      if (hi <= 0) continue;
      if (Math.min(a, b) <= 0) {
        out[i] = hi;
        continue;
      }
      const s = clamp4(sync[i], 0, 1);
      const p = HAND_P_ALT + (HAND_P_SYNC - HAND_P_ALT) * s;
      const lo = Math.min(a, b) / hi;
      out[i] = hi * Math.pow(1 + Math.pow(lo, p), 1 / p);
    }
    return out;
  }
  var HOLD_PRESS_W = [
    [0, 1, 0.2, 0.15],
    [1, 0, 0.2, 0.2],
    [0.2, 0.2, 0, 1],
    [0.15, 0.2, 1, 0]
  ];
  var LN_WEIGHT = 0.05;
  var REL_GAIN = 0.75;
  var REL_MID = 0.75;
  var REL_GAP_WEIGHT = 0.5;
  var LX_GAIN = 0.8;
  var LX_RAMP_MS = 150;
  var LX_STACK = 1;
  function holdCosts(x, byColumn, noteSequence, grid) {
    const tailSequence = noteSequence.filter((note) => note.t >= 0);
    tailSequence.sort((a, b) => a.t - b.t);
    const releaseStep = zeros(grid.length);
    const weightStep = zeros(grid.length);
    const crossStep = zeros(grid.length);
    const invX = 1 / x;
    const sigmoid = (value) => 1 / (1 + Math.exp(-5 * (value - REL_MID)));
    const columnTimes = byColumn.map((notes) => headTimes(notes));
    const releases = [];
    const intensities = [];
    for (const note of tailSequence) {
      const length = note.t - note.h;
      if (length <= LN_TAP_MS) continue;
      let nextHead = 1e9;
      const times = columnTimes[note.k];
      const index = lowerBound(times, note.h);
      if (index + 1 < times.length) nextHead = times[index + 1];
      const sHead = sigmoid(1e-3 * (length - LN_TAP_MS) * invX);
      const sTail = sigmoid(1e-3 * Math.max(nextHead - note.t, 0) * invX);
      releases.push(note);
      intensities.push((sHead + REL_GAP_WEIGHT * sTail) / (1 + REL_GAP_WEIGHT));
    }
    for (let i = 0; i + 1 < releases.length; i += 1) {
      const tStart = releases[i].t;
      const tEnd = releases[i + 1].t;
      if (tEnd <= tStart) continue;
      const delta = 1e-3 * (tEnd - tStart);
      const value = REL_GAIN * 0.08 / Math.sqrt(delta) * invX * (1 + 0.8 * (intensities[i] + intensities[i + 1]));
      addSpan(releaseStep, grid, tStart, tEnd, value);
    }
    for (const note of noteSequence) {
      if (note.t < 0) continue;
      addSpan(weightStep, grid, note.h, note.h + 1, 1e3 * LN_WEIGHT);
    }
    const holds = [[], [], [], []];
    for (let k = 0; k < 4; k += 1) {
      for (const note of byColumn[k]) {
        if (note.t >= 0) holds[k].push(note);
      }
    }
    const cursor = [0, 0, 0, 0];
    for (const press of noteSequence) {
      const t = press.h;
      let sum = 0;
      let worst = 0;
      for (let k = 0; k < 4; k += 1) {
        if (k === press.k) continue;
        const columnHolds = holds[k];
        while (cursor[k] < columnHolds.length && columnHolds[cursor[k]].t < t) cursor[k] += 1;
        if (cursor[k] >= columnHolds.length) continue;
        const hold = columnHolds[cursor[k]];
        const d = Math.min(t - hold.h, hold.t - t);
        if (d <= 0) continue;
        const pair = HOLD_PRESS_W[k][press.k] * Math.min(1, d / LX_RAMP_MS);
        sum += pair;
        worst = Math.max(worst, pair);
      }
      if (sum <= 0) continue;
      const accumulated = worst + LX_STACK * (sum - worst);
      addSpan(crossStep, grid, t, t + 1, 1e3 * LX_GAIN * accumulated);
    }
    const [rel, weight, cross] = windowIntegrals(
      grid,
      [releaseStep, weightStep, crossStep],
      WINDOW_MS,
      [1e-3, 1e-3, 1e-3]
    );
    return { rel, weight, cross };
  }
  var RATING_SCALE = 7.528655953984781;
  var AGG_POWER = 3.8724;
  var AGG_TARGET_LOSS = 0.02;
  var SOLVE_STEPS = 40;
  var NOTE_DAMP_N = 60;
  var SCALE_A = 30;
  var SCALE_C = 290;
  function binStrain(strain) {
    const bin = new Array(strain.length).fill(-1);
    const lo = Math.log(1e-4);
    const step = Math.log(1.01);
    const groups = /* @__PURE__ */ new Map();
    for (let i = 0; i < strain.length; i += 1) {
      if (!(strain[i] > 1e-4)) continue;
      const key = Math.trunc((Math.log(strain[i]) - lo) / step);
      if (!groups.has(key)) groups.set(key, []);
      groups.get(key).push(i);
    }
    const keys = [...groups.keys()].sort((a, b) => a - b);
    const dp = [];
    for (const key of keys) {
      const indexes = groups.get(key);
      let sum = 0;
      for (const index of indexes) sum += strain[index];
      for (const index of indexes) bin[index] = dp.length;
      dp.push(Math.pow(sum / indexes.length, AGG_POWER));
    }
    return { bin, dp };
  }
  function solveSkill(binWeights, dp, meanWeight) {
    const target = AGG_TARGET_LOSS * meanWeight;
    let capacity = 0;
    let maxDp = 0;
    for (let b = 0; b < binWeights.length; b += 1) {
      if (binWeights[b] > 0) {
        capacity += binWeights[b];
        maxDp = Math.max(maxDp, dp[b]);
      }
    }
    if (capacity <= target || maxDp <= 0) return 0;
    let lo = Math.log(maxDp) - 200;
    let hi = Math.log(maxDp) + 60;
    for (let step = 0; step < SOLVE_STEPS; step += 1) {
      const mid = 0.5 * (lo + hi);
      const inv = Math.exp(-mid);
      let loss = 0;
      for (let b = 0; b < binWeights.length; b += 1) {
        if (binWeights[b] > 0) loss += binWeights[b] * (1 - Math.exp(-0.05 * dp[b] * inv));
      }
      if (loss > target) lo = mid;
      else hi = mid;
    }
    return Math.exp(0.5 * (lo + hi) / AGG_POWER);
  }
  function ratingFromBins(binned, weights, totalNotes) {
    let totalWeight = 0;
    for (const weight of weights) totalWeight += weight;
    if (totalWeight <= 0) return 0;
    const binWeights = zeros(binned.dp.length);
    for (let i = 0; i < weights.length; i += 1) {
      if (binned.bin[i] >= 0) binWeights[binned.bin[i]] += weights[i];
    }
    let raw = solveSkill(binWeights, binned.dp, totalWeight);
    raw *= totalNotes / (totalNotes + NOTE_DAMP_N);
    return raw * 0.975 * RATING_SCALE;
  }
  function noteWeights(grid, notes) {
    const times = headTimes(notes);
    const n = grid.length;
    const weights = zeros(n);
    let lo = 0;
    let hi = 0;
    for (let i = 0; i < n; i += 1) {
      while (lo < times.length && times[lo] < grid[i] - WINDOW_MS) lo += 1;
      while (hi < times.length && times[hi] < grid[i] + WINDOW_MS) hi += 1;
      const gap = i === 0 ? (grid[1] - grid[0]) / 2 : i === n - 1 ? (grid[n - 1] - grid[n - 2]) / 2 : (grid[i + 1] - grid[i - 1]) / 2;
      weights[i] = (hi - lo) * gap;
    }
    return weights;
  }
  function ratingPoints(raw) {
    return raw > 0 ? SCALE_A * Math.log1p(raw / SCALE_C) : 0;
  }
  function strainPoints(strain) {
    return ratingPoints(strain * 0.975 * RATING_SCALE);
  }
  var GRID_MS = 25;
  var DUP_MS = 10;
  var LN_W = 3.997;
  var LN_X = 1.3275;
  function analyse(notes, withGraph = false) {
    const sequence = [];
    const last = [-1, -1, -1, -1];
    for (const note of notes) {
      const j = last[note.k];
      if (j >= 0 && note.h - sequence[j].h <= DUP_MS) {
        sequence[j].t = Math.max(sequence[j].t, note.t);
        continue;
      }
      last[note.k] = sequence.length;
      sequence.push({ ...note });
    }
    if (sequence.length < 2) {
      return { rating: 0, grid: [], graph: [] };
    }
    const byColumn = [[], [], [], []];
    const byHand = [[], []];
    let end = 0;
    for (const note of sequence) {
      byColumn[note.k].push(note);
      byHand[Math.floor(note.k / 2)].push(note);
      end = Math.max(end, note.h, note.t);
    }
    const grid = [];
    for (let t = 0; t <= end + 1e3; t += GRID_MS) grid.push(t);
    const x = hitWindowUnit();
    const { strain, able } = techniqueStrain(x, byColumn, grid);
    const holds = [null, null];
    for (let h = 0; h < 2; h += 1) {
      const columns = [[], [], [], []];
      for (let c = 2 * h; c < 2 * h + 2; c += 1) columns[c] = byColumn[c];
      holds[h] = holdCosts(x, columns, byHand[h], grid);
      for (let i = 0; i < grid.length; i += 1) {
        const l = holds[h].rel[i] + holds[h].weight[i] + holds[h].cross[i];
        if (l > 0) strain[h][i] += LN_W * Math.pow(l, LN_X);
      }
    }
    const rested = withGraph ? strain.map((values) => values.slice()) : null;
    const weights = [noteWeights(grid, byHand[0]), noteWeights(grid, byHand[1])];
    applyStamina(grid, strain, weights);
    const rows = buildRows(sequence);
    const sync = handSync(able, rows, grid);
    const combined = combineHands(strain, sync);
    const graph = withGraph ? combineHands(rested, sync).map(strainPoints) : [];
    const overallWeights = noteWeights(grid, sequence);
    const totalNotes = sequence.length;
    const binned = binStrain(combined);
    const raw = ratingFromBins(binned, overallWeights, totalNotes);
    return { rating: ratingPoints(raw), grid, graph };
  }
  var XDC1_SCOPE_MIN_RATING = 56.2281;
  var XDC1_RATING_DAN_KNOTS = Object.freeze([
    [56.2457, 10.5],
    [56.2855, 10.52],
    [56.4662, 10.58],
    [56.6748, 10.66],
    [56.6979, 10.66],
    [56.8091, 10.7],
    [56.9228, 10.75],
    [56.9387, 10.75],
    [56.9793, 10.77],
    [56.9979, 10.77],
    [57.0081, 10.78],
    [57.2723, 10.88],
    [57.7027, 11.03],
    [57.7613, 11.06],
    [57.8102, 11.07],
    [57.8729, 11.1],
    [58.0741, 11.17],
    [58.0859, 11.18],
    [58.8904, 11.47],
    [59.0046, 11.52],
    [59.1394, 11.56],
    [59.2864, 11.62],
    [59.3629, 11.64],
    [59.5332, 11.71],
    [59.7566, 11.78],
    [59.9043, 11.84],
    [59.9836, 11.86],
    [60.4924, 12.04],
    [60.8486, 12.15],
    [61.1076, 12.24],
    [61.225, 12.27],
    [61.3015, 12.3],
    [61.3909, 12.32],
    [61.8702, 12.47],
    [62.0354, 12.51],
    [62.1477, 12.55],
    [62.2152, 12.56],
    [62.2251, 12.57],
    [62.4736, 12.64],
    [62.5819, 12.66],
    [62.7811, 12.72],
    [62.9239, 12.75],
    [63.1747, 12.82],
    [63.2892, 12.84],
    [63.6497, 12.93],
    [64.0341, 13.01],
    [64.0417, 13.02],
    [64.1167, 13.03],
    [64.2274, 13.06],
    [64.6646, 13.14],
    [64.6774, 13.15],
    [64.776, 13.17],
    [64.9719, 13.2],
    [65.1055, 13.23],
    [65.1436, 13.23],
    [65.1539, 13.24],
    [65.2878, 13.26],
    [65.3145, 13.27],
    [65.4167, 13.28],
    [65.7317, 13.34],
    [65.7761, 13.34],
    [65.7848, 13.35],
    [65.8349, 13.35],
    [66.0271, 13.39],
    [66.147, 13.4],
    [66.3024, 13.43],
    [66.3418, 13.43],
    [66.3663, 13.44],
    [66.5209, 13.46],
    [66.5409, 13.47],
    [66.6634, 13.48],
    [66.7362, 13.5],
    [66.7933, 13.5],
    [66.8095, 13.51],
    [66.8476, 13.51],
    [66.8772, 13.52],
    [67.2771, 13.57],
    [67.5118, 13.61],
    [67.5686, 13.61],
    [67.7197, 13.64],
    [67.7625, 13.64],
    [67.7925, 13.65],
    [67.9381, 13.67],
    [67.9881, 13.67],
    [68.0871, 13.69],
    [68.1492, 13.69],
    [68.1598, 13.7],
    [68.2924, 13.71],
    [68.3093, 13.72],
    [68.38, 13.72],
    [68.4731, 13.74],
    [68.615, 13.75],
    [68.6215, 13.76],
    [68.7583, 13.77],
    [68.7744, 13.78],
    [68.8377, 13.78],
    [68.8557, 13.79],
    [68.9151, 13.79],
    [68.9306, 13.8],
    [69.0069, 13.8],
    [69.017, 13.81],
    [69.0842, 13.81],
    [69.1041, 13.82],
    [69.1629, 13.82],
    [69.175, 13.83],
    [69.2287, 13.83],
    [69.248, 13.84],
    [69.3271, 13.84],
    [69.3657, 13.85],
    [69.4067, 13.85],
    [69.4107, 13.86],
    [69.4818, 13.86],
    [69.5068, 13.87],
    [69.5477, 13.87],
    [69.5719, 13.88],
    [69.6477, 13.88],
    [69.6548, 13.89],
    [69.7284, 13.89],
    [69.7482, 13.9],
    [69.8116, 13.9],
    [69.8224, 13.91],
    [69.8932, 13.91],
    [69.92, 13.92],
    [69.9782, 13.92],
    [69.9869, 13.93],
    [70.0357, 13.93],
    [70.0666, 13.94],
    [70.1457, 13.94],
    [70.1506, 13.95],
    [70.2254, 13.95],
    [70.244, 13.96],
    [70.3066, 13.96],
    [70.3194, 13.97],
    [70.3934, 13.97],
    [70.402, 13.98],
    [70.4753, 13.98],
    [70.4834, 13.99],
    [70.5603, 13.99],
    [70.5692, 14],
    [70.647, 14],
    [70.65, 14.01],
    [70.7332, 14.01],
    [70.7368, 14.02],
    [70.8105, 14.02],
    [70.8187, 14.03],
    [70.8975, 14.03],
    [70.9041, 14.04],
    [70.9857, 14.04],
    [70.9969, 14.05],
    [71.053, 14.05],
    [71.0759, 14.06],
    [71.1564, 14.06],
    [71.1613, 14.07],
    [71.2388, 14.07],
    [71.2423, 14.08],
    [71.3266, 14.08],
    [71.3522, 14.09],
    [71.4048, 14.09],
    [71.4122, 14.1],
    [71.5797, 14.11],
    [71.6064, 14.12],
    [71.6637, 14.12],
    [71.6789, 14.13],
    [71.751, 14.13],
    [71.7559, 14.14],
    [71.8359, 14.14],
    [71.8491, 14.15],
    [71.922, 14.15],
    [71.9238, 14.16],
    [72.0061, 14.16],
    [72.0124, 14.17],
    [72.0811, 14.17],
    [72.0966, 14.18],
    [72.1747, 14.18],
    [72.1799, 14.19],
    [72.257, 14.19],
    [72.2684, 14.2],
    [72.3338, 14.2],
    [72.35, 14.21],
    [72.4286, 14.21],
    [72.4397, 14.22],
    [72.5129, 14.22],
    [72.5221, 14.23],
    [72.5981, 14.23],
    [72.6134, 14.24],
    [72.6868, 14.24],
    [72.6932, 14.25],
    [72.7629, 14.25],
    [72.7733, 14.26],
    [72.8507, 14.26],
    [72.8653, 14.27],
    [72.9365, 14.27],
    [72.9603, 14.28],
    [73.0111, 14.28],
    [73.0397, 14.29],
    [73.0927, 14.29],
    [73.3052, 14.32],
    [73.3518, 14.32],
    [73.3702, 14.33],
    [73.4169, 14.33],
    [73.5323, 14.35],
    [73.5941, 14.35],
    [73.6983, 14.37],
    [73.7752, 14.37],
    [73.8081, 14.38],
    [73.8526, 14.38],
    [73.8734, 14.39],
    [74.1039, 14.41],
    [74.1103, 14.42],
    [74.1779, 14.42],
    [74.1987, 14.43],
    [74.3418, 14.44],
    [74.3572, 14.45],
    [74.5098, 14.46],
    [74.5352, 14.47],
    [74.9719, 14.52],
    [75.0777, 14.54],
    [75.3078, 14.56],
    [75.3196, 14.57],
    [75.3833, 14.57],
    [75.4193, 14.58],
    [75.7882, 14.63],
    [75.906, 14.64],
    [75.9489, 14.65],
    [76.001, 14.65],
    [76.0137, 14.66],
    [76.2776, 14.69],
    [76.3135, 14.7],
    [76.3765, 14.7],
    [76.4059, 14.71],
    [76.6656, 14.74],
    [76.688, 14.75],
    [76.7485, 14.75],
    [76.7591, 14.76],
    [77.0198, 14.79],
    [77.1932, 14.82],
    [77.2617, 14.82],
    [77.2816, 14.83],
    [77.746, 14.89],
    [77.9723, 14.93],
    [78.1229, 14.95],
    [78.1682, 14.95],
    [78.1856, 14.96],
    [78.4403, 14.99],
    [78.4634, 15],
    [78.7372, 15.04],
    [78.7869, 15.04],
    [78.7955, 15.05],
    [78.9889, 15.07],
    [79.3872, 15.14],
    [79.4355, 15.14],
    [79.5183, 15.16],
    [79.6351, 15.17],
    [79.8522, 15.21],
    [79.896, 15.21],
    [79.9137, 15.22],
    [80.0735, 15.24],
    [80.0883, 15.25],
    [80.1513, 15.26],
    [80.2043, 15.26],
    [80.2763, 15.28],
    [80.4111, 15.3],
    [80.4514, 15.3],
    [80.4731, 15.31],
    [80.7166, 15.35],
    [80.7612, 15.35],
    [80.7761, 15.36],
    [81.1938, 15.42],
    [81.3234, 15.45],
    [81.484, 15.47],
    [81.5002, 15.48],
    [81.7908, 15.53],
    [81.8287, 15.53],
    [81.9506, 15.55],
    [82.4888, 15.65],
    [82.7535, 15.69],
    [82.7743, 15.7],
    [82.8119, 15.7],
    [83.1718, 15.77],
    [83.3822, 15.8],
    [83.6818, 15.86],
    [83.9397, 15.9],
    [83.9539, 15.91],
    [84.23, 15.96],
    [84.2587, 15.96],
    [84.2792, 15.97],
    [84.3806, 15.98],
    [85.0276, 16.1],
    [85.2025, 16.14],
    [85.6174, 16.21],
    [86.5663, 16.39],
    [86.838, 16.45],
    [86.8875, 16.45],
    [89.0059, 16.86],
    [91.2128, 17.26],
    [91.3217, 17.27],
    [92.4651, 17.46],
    [94.525, 17.77],
    [97.0001, 18.11],
    [97.8078, 18.23],
    [98.3042, 18.29],
    [100.2364, 18.56]
  ]);
  function xdc1RatingToDan(rating) {
    const value = Number(rating);
    if (!Number.isFinite(value) || value <= 0) return 0;
    if (value < XDC1_SCOPE_MIN_RATING) {
      return value * (10.5 / XDC1_SCOPE_MIN_RATING);
    }
    const knots = XDC1_RATING_DAN_KNOTS;
    if (value <= knots[0][0]) return knots[0][1];
    const last = knots.length - 1;
    if (value >= knots[last][0]) return knots[last][1];
    let lo = 0;
    let hi = last;
    while (hi - lo > 1) {
      const mid = lo + hi >> 1;
      if (knots[mid][0] <= value) lo = mid;
      else hi = mid;
    }
    const [x0, y0] = knots[lo];
    const [x1, y1] = knots[hi];
    return y0 + (value - x0) / (x1 - x0) * (y1 - y0);
  }
  var starFromDan = (dan) => 3.4 + 0.38 * dan;
  function buildNotes(parsedData, speedRate) {
    const rate = Number(speedRate) > 0 ? Number(speedRate) : 1;
    const notes = [];
    const count = parsedData.noteStarts.length;
    for (let i = 0; i < count; i += 1) {
      const column = Number(parsedData.columns[i]);
      let head = Number(parsedData.noteStarts[i]);
      let tail = (Number(parsedData.noteTypes[i]) & 128) !== 0 ? Number(parsedData.noteEnds[i]) : -1;
      if (rate !== 1) {
        head = Math.floor(head / rate);
        if (tail >= 0) tail = Math.floor(tail / rate);
      }
      if (head < 0) continue;
      if (tail >= 0 && tail < head) tail = -1;
      notes.push({ k: column, h: head, t: tail });
    }
    notes.sort((a, b) => a.h !== b.h ? a.h - b.h : a.k - b.k);
    return notes;
  }
  function unsupportedResult(columnCount2, lnRatio, reason) {
    return {
      star: Number.NaN,
      lnRatio,
      columnCount: columnCount2,
      graph: null,
      estDiff: `Unsupported: ${reason}`,
      numericDifficulty: null,
      numericDifficultyHint: null,
      rawNumericDifficulty: null,
      actualEstimatorAlgorithm: "XDC1",
      unsupported: true
    };
  }
  function runXdc1EstimatorFromText(osuText, options = {}, parsed = null) {
    const speedRate = options.speedRate ?? 1;
    const withGraph = options.withGraph === true;
    const sourceParser = parsed && typeof parsed?.getParsedData === "function" ? parsed : new OsuFileParser(osuText);
    if (!parsed || !parsed?.process) sourceParser.process();
    let parser = sourceParser;
    const cvtText = String(options.cvtFlag ?? "").toUpperCase();
    if (cvtText.includes("IN") || cvtText.includes("HO")) {
      parser = parsed ? cloneOsuParser(sourceParser) : sourceParser;
      try {
        if (cvtText.includes("IN")) parser.modIN();
        if (cvtText.includes("HO")) parser.modHO();
      } catch {
      }
    }
    const parsedData = parser.getParsedData();
    const columnCount2 = Number(parsedData.columnCount) || 0;
    const lnRatio = Number(parsedData.lnRatio) || 0;
    if (columnCount2 !== 4) {
      return unsupportedResult(columnCount2, lnRatio, "4K only");
    }
    if (parsedData.status === "Fail" || parsedData.status === "NotMania") {
      return unsupportedResult(columnCount2, lnRatio, "parse failed");
    }
    const notes = buildNotes(parsedData, speedRate);
    if (notes.length < 2) {
      return unsupportedResult(columnCount2, lnRatio, "too few notes");
    }
    const analysis = analyse(notes, withGraph);
    const rating = Number(analysis.rating);
    if (!Number.isFinite(rating)) {
      return unsupportedResult(columnCount2, lnRatio, "calculation failed");
    }
    if (rating < XDC1_SCOPE_MIN_RATING) {
      return unsupportedResult(columnCount2, lnRatio, "below Alpha Low");
    }
    const calibratedDan = xdc1RatingToDan(rating);
    const numericDifficulty = Number(calibratedDan.toFixed(2));
    const rcLabel = calibratedDan < 10.52 ? "Alpha low" : numericToRcLabel(calibratedDan);
    const estDiff3 = rcLabel;
    const graph = withGraph && analysis.grid.length > 0 ? {
      times: analysis.grid,
      // 与 Sunny/Daniel 共用同一套图表平滑（100ms 重采样 + 800ms Gaussian），
      // 避免 25ms 原始 strain 在图表上呈现为毛刺。
      values: smoothDForGraph(
        analysis.grid,
        analysis.graph,
        notes.map((note) => [note.k, note.h, note.t])
      ).map((value) => starFromDan(xdc1RatingToDan(value)))
    } : null;
    return {
      star: Number(starFromDan(calibratedDan).toFixed(4)),
      lnRatio,
      columnCount: columnCount2,
      graph,
      estDiff: estDiff3,
      numericDifficulty,
      numericDifficultyHint: "xdc1-v1",
      rawNumericDifficulty: Number(rating.toFixed(4)),
      actualEstimatorAlgorithm: "XDC1"
    };
  }

  // build/mma/ManiaMapAnalyser by Leo_Black/js/estimator/polarisCorrection.js
  var POLARIS_LEVEL_KNOTS = Object.freeze([
    -0.75,
    -0.25,
    0.25,
    0.75,
    1.25,
    1.75,
    2.25,
    2.75,
    3.25,
    3.75,
    4.25,
    4.75,
    5.25,
    5.75,
    6.25,
    6.75,
    7.25,
    7.75,
    8.25,
    8.75,
    9.25,
    9.75,
    10.25,
    10.75,
    11.25,
    11.75,
    12.25,
    12.75,
    13.25
  ]);
  var B_RC_FIT = Object.freeze([
    -0.376,
    -0.376,
    -0.228,
    3e-3,
    0.116,
    0.164,
    0.252,
    0.397,
    0.486,
    0.36,
    0.143,
    0.042,
    0.11,
    0.209,
    0.229,
    0.223,
    0.238,
    0.212,
    0.09,
    -0.033,
    -0.05,
    0.012,
    0.041,
    0.039,
    0.032,
    0,
    -0.014,
    -0.036,
    -0.087
  ]);
  var R_RC_FIT = Object.freeze([
    0.022,
    0.022,
    0,
    0,
    0.077,
    0,
    0,
    0,
    0.123,
    0.441,
    0.567,
    0.492,
    0.678,
    0.945,
    0.914,
    0.833,
    0.926,
    1.064,
    1.133,
    1.166,
    1.098,
    0.957,
    0.833,
    0.729,
    0.633,
    0.511,
    0.42,
    0.324,
    0.187
  ]);
  var B_LN_FIT = Object.freeze([
    -0.054,
    -0.054,
    -0.054,
    -0.054,
    -0.068,
    -0.066,
    -0.051,
    -0.023,
    0.057,
    0.044,
    -0.017,
    0.053,
    0.13,
    0.174,
    0.118,
    -0.113,
    -0.251,
    -0.228,
    -0.225,
    -0.296,
    -0.312,
    -0.182,
    -0.043,
    0.01,
    -7e-3,
    -0.084,
    -0.172,
    -0.191,
    -0.165
  ]);
  var R_LN_FIT = Object.freeze([
    0.144,
    0.144,
    0.144,
    0.144,
    0.144,
    0.144,
    0.144,
    0.144,
    0.144,
    0.144,
    0.144,
    0.144,
    0.144,
    0.144,
    0.144,
    0.144,
    0.144,
    0.144,
    0.18,
    0.253,
    0.289,
    0.289,
    0.303,
    0.29,
    0.277,
    0.236,
    0.155,
    0.241,
    0.381
  ]);
  var H_LN = Object.freeze([
    [0.4375, 0.06],
    [0.575, 0.264],
    [0.725, 0.306],
    [0.85, 0.136],
    [0.935, 0.429],
    [0.99, 1.001]
  ]);
  var POLARIS_MIN_LEVEL_STEP = 0.05;
  function repairPolarisCurve(side, fitB, fitR) {
    const violations = [];
    const R = fitR.map((value, i) => {
      if (value >= 0) {
        return value;
      }
      violations.push({ side, kind: "rate", level: POLARIS_LEVEL_KNOTS[i], value });
      return 0;
    });
    const B = fitB.slice();
    for (let i = 1; i < POLARIS_LEVEL_KNOTS.length; i += 1) {
      const span = POLARIS_LEVEL_KNOTS[i] - POLARIS_LEVEL_KNOTS[i - 1];
      const requiredDeltaB = POLARIS_MIN_LEVEL_STEP - span - Math.min(0, R[i] - R[i - 1]);
      const actualDeltaB = B[i] - B[i - 1];
      if (actualDeltaB < requiredDeltaB) {
        violations.push({
          side,
          kind: "level",
          level: POLARIS_LEVEL_KNOTS[i],
          step: span + actualDeltaB
        });
        B[i] = B[i - 1] + requiredDeltaB;
      }
    }
    return { B: Object.freeze(B), R: Object.freeze(R), violations };
  }
  var REPAIRED = {
    "7K:RC": repairPolarisCurve("RC", B_RC_FIT, R_RC_FIT),
    "7K:LN": repairPolarisCurve("LN", B_LN_FIT, R_LN_FIT)
  };
  function curveFor(keyCount, side) {
    if (Number(keyCount) !== 7) {
      return null;
    }
    return side === "LN" ? REPAIRED["7K:LN"] : REPAIRED["7K:RC"];
  }
  function hasPolarisCurve(keyCount, side) {
    return curveFor(keyCount, side) !== null;
  }
  var POLARIS_MONOTONICITY = Object.freeze({
    minLevelStep: POLARIS_MIN_LEVEL_STEP,
    rawViolations: Object.freeze(Object.keys(REPAIRED).flatMap(
      (name) => REPAIRED[name].violations.map((v) => Object.freeze({ curve: name, ...v }))
    )),
    repaired: Object.keys(REPAIRED).some((name) => REPAIRED[name].violations.length > 0)
  });
  function interpCurve(values, x) {
    const knots = POLARIS_LEVEL_KNOTS;
    if (x <= knots[0]) {
      return values[0];
    }
    if (x >= knots[knots.length - 1]) {
      return values[values.length - 1];
    }
    for (let i = 0; i < knots.length - 1; i += 1) {
      if (x >= knots[i] && x <= knots[i + 1]) {
        const t = (x - knots[i]) / (knots[i + 1] - knots[i]);
        return values[i] + (values[i + 1] - values[i]) * t;
      }
    }
    return values[values.length - 1];
  }
  function interpKnots(pairs, x) {
    if (x <= pairs[0][0]) {
      return pairs[0][1];
    }
    if (x >= pairs[pairs.length - 1][0]) {
      return pairs[pairs.length - 1][1];
    }
    for (let i = 0; i < pairs.length - 1; i += 1) {
      const [x0, y0] = pairs[i];
      const [x1, y1] = pairs[i + 1];
      if (x >= x0 && x <= x1) {
        const t = x1 > x0 ? (x - x0) / (x1 - x0) : 0;
        return y0 + (y1 - y0) * t;
      }
    }
    return pairs[pairs.length - 1][1];
  }
  function computePolarisCorrection({ side, level, rate, lnRatio = 0, keyCount = 7 }) {
    const lv = Number(level);
    const r = Number(rate);
    if (!Number.isFinite(lv) || !Number.isFinite(r) || r < 1) {
      return 0;
    }
    const curve = curveFor(keyCount, side);
    if (!curve) {
      return 0;
    }
    let corr = interpCurve(curve.B, lv);
    if (r > 1) {
      corr += interpCurve(curve.R, lv) * Math.min(1, (r - 1) / 0.5);
    }
    if (side === "LN") {
      corr += interpKnots(H_LN, Number(lnRatio));
    }
    return corr;
  }

  // build/mma/ManiaMapAnalyser by Leo_Black/js/estimator/polarisEstimator.js
  var TIER_OFFSETS = Object.freeze({
    "low": -0.4,
    "mid/low": -0.2,
    "mid": 0,
    "mid/high": 0.2,
    "high": 0.4
  });
  function buildLevelMap(table) {
    const seen = /* @__PURE__ */ new Map();
    const xs = [];
    const ys = [];
    const bandLevels = [];
    const bandLabels = [];
    let prevLevel = null;
    for (const [lo, hi, label] of table) {
      const parts = label.split(" ");
      const tier = parts[parts.length - 1];
      const base = parts.slice(0, -1).join(" ");
      if (!seen.has(base)) {
        const tok = base.split(" ").pop();
        let level;
        if (/^\d+$/.test(tok) && !base.startsWith("Wild")) {
          level = base.startsWith("Intro") ? Number(tok) - 3 : Number(tok);
        } else {
          level = prevLevel === null ? 0 : prevLevel + 1;
        }
        seen.set(base, level);
        prevLevel = level;
      }
      const value = seen.get(base) + TIER_OFFSETS[tier];
      const pushPoint = (x, y) => {
        if (xs.length === 0 || x > xs[xs.length - 1]) {
          xs.push(x);
          ys.push(y);
        }
      };
      pushPoint(lo, value - 0.1);
      pushPoint(hi, value + 0.1);
      bandLevels.push(value);
      bandLabels.push(label);
    }
    const last = xs.length - 1;
    const i0 = Math.min(10, last);
    const i1 = Math.max(0, last - 10);
    const s0 = xs[i0] > xs[0] ? (ys[i0] - ys[0]) / (xs[i0] - xs[0]) : 0;
    const s1 = xs[last] > xs[i1] ? (ys[last] - ys[i1]) / (xs[last] - xs[i1]) : 0;
    return { xs, ys, s0, s1, bandLevels, bandLabels };
  }
  var levelMapCache = /* @__PURE__ */ new WeakMap();
  function getLevelMap(table) {
    let map = levelMapCache.get(table);
    if (!map) {
      map = buildLevelMap(table);
      levelMapCache.set(table, map);
    }
    return map;
  }
  function starToLevel(map, star) {
    const { xs, ys, s0, s1 } = map;
    const x = Number(star);
    if (x <= xs[0]) {
      return ys[0] + (x - xs[0]) * s0;
    }
    const last = xs.length - 1;
    if (x >= xs[last]) {
      return ys[last] + (x - xs[last]) * s1;
    }
    let lo = 0;
    let hi = last;
    while (hi - lo > 1) {
      const mid = lo + hi >> 1;
      if (xs[mid] <= x) {
        lo = mid;
      } else {
        hi = mid;
      }
    }
    const t = (x - xs[lo]) / (xs[hi] - xs[lo]);
    return ys[lo] + (ys[hi] - ys[lo]) * t;
  }
  function levelToLabel(map, level, star, table) {
    const first = table[0];
    const last = table[table.length - 1];
    if (star < first[0]) {
      return `< ${first[2]}`;
    }
    if (star > last[1]) {
      return `> ${last[2]}`;
    }
    let best = 0;
    let bestDistance = Infinity;
    for (let i = 0; i < map.bandLevels.length; i += 1) {
      const distance = Math.abs(level - map.bandLevels[i]);
      if (distance < bestDistance) {
        bestDistance = distance;
        best = i;
      }
    }
    return map.bandLabels[best];
  }
  function splitSunnyHalves(estDiff3) {
    const parts = String(estDiff3 ?? "").split("||").map((part) => part.trim()).filter(Boolean);
    if (parts.length >= 2) {
      return { rc: parts[0], ln: parts[parts.length - 1] };
    }
    return { rc: parts[0] ?? "", ln: null };
  }
  function calibrateHalf(table, { star, rate, lnRatio, side, keyCount }) {
    if (!table || !hasPolarisCurve(keyCount, side)) {
      return null;
    }
    const map = getLevelMap(table);
    const base = starToLevel(map, star);
    const level = base + computePolarisCorrection({ side, level: base, rate, lnRatio, keyCount });
    return {
      label: levelToLabel(map, level, star, table),
      base,
      level,
      inRange: star >= table[0][0] && star <= table[table.length - 1][1]
    };
  }
  function calibrateTableHalves({ columnCount: columnCount2, star, rate, lnRatio, extendedEstimationRange = false }) {
    const kc = Number(columnCount2);
    const keys = DAN_INDEX[kc];
    const s = Number(star);
    const r = Number(rate);
    const lr = Number(lnRatio);
    if (!keys || !Number.isFinite(s) || !Number.isFinite(r) || !Number.isFinite(lr)) {
      return null;
    }
    const pick = (which) => (extendedEstimationRange ? keys[which]?.extended : keys[which]?.default) ?? keys[which]?.default ?? null;
    return {
      rc: calibrateHalf(pick("RC"), { star: s, rate: r, lnRatio: lr, side: "RC", keyCount: kc }),
      ln: calibrateHalf(pick("LN"), { star: s, rate: r, lnRatio: lr, side: "LN", keyCount: kc })
    };
  }
  function runPolarisEstimatorFromText(osuText, options = {}, parsed = null) {
    const sunny = options.precomputedSunnyResult || runSunnyEstimatorFromText(osuText, options, parsed);
    const columnCount2 = Number(sunny.columnCount);
    const is7k = columnCount2 === 7;
    const star = Number(sunny.star);
    const lnRatio = Number(sunny.lnRatio);
    const cvtText = String(options.cvtFlag ?? "").toUpperCase();
    const hasCvtFlag = cvtText.includes("IN") || cvtText.includes("HO");
    if (!is7k || !Number.isFinite(star) || !Number.isFinite(lnRatio) || hasCvtFlag) {
      return { ...sunny, actualEstimatorAlgorithm: "Sunny" };
    }
    const rate = Number(options.speedRate ?? 1) || 1;
    const halves = calibrateTableHalves({
      columnCount: columnCount2,
      star,
      rate,
      lnRatio,
      extendedEstimationRange: options.extendedEstimationRange === true
    });
    const rcLabel = halves?.rc?.label ?? splitSunnyHalves(sunny.estDiff).rc;
    const rcBase = halves?.rc?.base ?? null;
    const rcLevel = halves?.rc?.level ?? null;
    const lnLabel = halves?.ln?.label ?? null;
    const lnBase = halves?.ln?.base ?? null;
    const lnLevel = halves?.ln?.level ?? null;
    const showLnHalf = lnLabel !== null && !(lnRatio < 0.15 && options.enableAlwaysShowLNDifficulty !== true);
    const estDiff3 = showLnHalf ? `${rcLabel} || ${lnLabel}` : rcLabel;
    let numericDifficulty = sunny.numericDifficulty;
    if (is7k && rcLevel !== null) {
      numericDifficulty = halves.rc.inRange ? Number(rcLevel.toFixed(2)) : null;
    }
    return {
      ...sunny,
      estDiff: estDiff3,
      numericDifficulty,
      numericDifficultyHint: null,
      actualEstimatorAlgorithm: "Polaris",
      debug: {
        rate,
        keyCount: columnCount2,
        rcBase: rcBase === null ? null : Number(rcBase.toFixed(4)),
        rcLevel: rcLevel === null ? null : Number(rcLevel.toFixed(4)),
        lnBase: lnBase === null ? null : Number(lnBase.toFixed(4)),
        lnLevel: lnLevel === null ? null : Number(lnLevel.toFixed(4))
      }
    };
  }

  // build/mma/ManiaMapAnalyser by Leo_Black/js/estimator/mixedEstimator.js
  var MIXED_SUPPORTED_KEYS = /* @__PURE__ */ new Set([4, 6, 7]);
  var XDC1_RC_DISCREPANCY_MIN_DELTA = 0.5;
  var XDC1_RC_OVERRIDE_MIN_DELTA = 0.5;
  var XDC1_RC_FUSION_WEIGHT = 0.5;
  var RC_AZUSA_COMPANELLA_FUSION_WEIGHT = 0.5;
  var LOW_BAND_COMPANELLA_STAR_MAX = 9;
  var RC_FUSION_LOW_BAND_MAX = 11;
  var AZUSA_RC_PREFERENCE = Object.freeze({
    balancedHandScreenMaxBias: 6e-3,
    balancedHandMaxBias: 3e-3,
    azusaHigherScreenMinDelta: 0.25,
    azusaHigherMinDelta: 0.4,
    anchorHeavyScreenMinRate: 0.72,
    anchorHeavyMinRate: 0.78,
    azusaLowerScreenMaxDelta: -0.55,
    azusaLowerMaxDelta: -0.7
  });
  function parseCvtFlags(value) {
    const normalized = String(value ?? "").toUpperCase();
    return {
      inEnabled: normalized.includes("IN"),
      hoEnabled: normalized.includes("HO")
    };
  }
  function splitDifficultyParts(value) {
    const text = String(value ?? "").trim();
    if (!text) {
      return { rc: "-", ln: "-" };
    }
    const parts = text.split("||").map((part) => part.trim()).filter((part) => part.length > 0);
    if (parts.length >= 2) {
      return {
        rc: parts[0],
        ln: parts[1]
      };
    }
    return {
      rc: parts[0] || text,
      ln: parts[0] || text
    };
  }
  function composeDifficultyFromRcLn(rcLabel, lnLabel, lnRatio) {
    const rc = String(rcLabel ?? "").trim();
    const ln = String(lnLabel ?? "").trim();
    const ratio = Number(lnRatio);
    if (!Number.isFinite(ratio) || ratio < 0.15) {
      return rc || ln || "-";
    }
    if (!rc) {
      return ln || "-";
    }
    if (!ln) {
      return rc;
    }
    return `${rc} || ${ln}`;
  }
  function isDanielTooLowDifficulty(value) {
    const text = String(value ?? "").trim();
    return /^<\s*alpha\b/i.test(text);
  }
  function tryRunDanielFallback(osuText, options, parsed) {
    try {
      return runDanielEstimatorFromText(osuText, options, parsed);
    } catch {
      return null;
    }
  }
  function tryRunAzusaFallback(osuText, options, parsed) {
    try {
      return runAzusaEstimatorFromText(osuText, options, parsed);
    } catch {
      return null;
    }
  }
  function tryRunRoxyFallback(osuText, options, parsed) {
    try {
      return runRoxyEstimatorFromText(osuText, options, parsed);
    } catch {
      return null;
    }
  }
  function tryRunXdc1Fallback(osuText, options, parsed) {
    try {
      return runXdc1EstimatorFromText(osuText, options, parsed);
    } catch {
      return null;
    }
  }
  function canUseRcResult(result) {
    if (!result || Number(result.columnCount) !== 4) {
      return false;
    }
    const estDiff3 = String(result.estDiff ?? "").trim();
    if (!estDiff3 || /^Invalid\b/i.test(estDiff3)) {
      return false;
    }
    const numeric = result.numericDifficulty;
    if (numeric === null || numeric === void 0 || numeric === "") {
      return false;
    }
    return true;
  }
  function canUseXdc1RcResult(result) {
    if (!result || result.unsupported === true || Number(result.columnCount) !== 4) {
      return false;
    }
    const estDiff3 = String(result.estDiff ?? "").trim();
    if (!estDiff3 || /^(Invalid|Unsupported)\b/i.test(estDiff3)) {
      return false;
    }
    return resultNumericValue(result) !== null;
  }
  function resultNumericValue(result) {
    const raw = result?.numericDifficulty;
    if (raw === null || raw === void 0) return null;
    const value = Number(raw);
    return Number.isFinite(value) ? value : null;
  }
  function hasActiveMarathonCorrection(options, baseNumeric) {
    const mc = options?.marathonCorrection;
    if (!mc || !Number.isFinite(Number(mc.durationS))) {
      return false;
    }
    return computeMarathonCorrection({
      durationS: mc.durationS,
      ettValues: mc.ettValues ?? null,
      numeric: baseNumeric
    }) > 0;
  }
  function isDeltaAtLeast(delta, threshold) {
    if (!Number.isFinite(delta) || !Number.isFinite(threshold)) {
      return false;
    }
    return Math.round(delta * 1e4) >= Math.round(threshold * 1e4);
  }
  function fuseSymmetricRcValues(xdc1Numeric, baseNumeric) {
    return Number((xdc1Numeric * XDC1_RC_FUSION_WEIGHT + baseNumeric * (1 - XDC1_RC_FUSION_WEIGHT)).toFixed(2));
  }
  function buildFusedRcOutcome(baseResult, xdc1Numeric, baseNumeric, algorithmName) {
    const fused = fuseSymmetricRcValues(xdc1Numeric, baseNumeric);
    return {
      selectedRework: baseResult,
      actualAlgorithm: algorithmName,
      estDiff: numericToRcLabel(fused),
      numericDifficulty: fused,
      numericDifficultyHint: null
    };
  }
  function resolveRoxyXdc1RcOutcome(osuText, options, parsed, roxyResult) {
    const roxyNumeric = resultNumericValue(roxyResult);
    if (!Number.isFinite(roxyNumeric) || hasActiveMarathonCorrection(options, roxyNumeric)) {
      return null;
    }
    const preview = tryRunXdc1Fallback(osuText, { ...options, withGraph: options?.withGraph === true }, parsed);
    if (!canUseXdc1RcResult(preview)) {
      return null;
    }
    const xdc1Numeric = resultNumericValue(preview);
    if (isDeltaAtLeast(Math.abs(xdc1Numeric - roxyNumeric), XDC1_RC_DISCREPANCY_MIN_DELTA)) {
      return {
        selectedRework: preview,
        actualAlgorithm: "XDC1",
        estDiff: preview.estDiff,
        numericDifficulty: preview.numericDifficulty,
        numericDifficultyHint: preview.numericDifficultyHint
      };
    }
    return buildFusedRcOutcome(roxyResult, xdc1Numeric, roxyNumeric, "Roxy+XDC1");
  }
  function resolveHighAzusaXdc1RcOutcome(osuText, options, parsed, azusaResult) {
    const azusaNumeric = resultNumericValue(azusaResult);
    if (!Number.isFinite(azusaNumeric) || azusaNumeric < RC_FUSION_LOW_BAND_MAX || hasActiveMarathonCorrection(options, azusaNumeric)) {
      return null;
    }
    const preview = tryRunXdc1Fallback(osuText, { ...options, withGraph: false }, parsed);
    if (!canUseXdc1RcResult(preview)) {
      return null;
    }
    return buildFusedRcOutcome(azusaResult, resultNumericValue(preview), azusaNumeric, "XDC1+Azusa");
  }
  function buildLowBandCompanellaPlan(rcResult, lnRatio, lnDifficulty, onDisagree, xdc1Candidate = null) {
    return {
      lnRatio,
      lnDifficulty,
      fuseRc: true,
      onDisagree,
      rcEstDiff: rcResult.estDiff,
      rcNumeric: resultNumericValue(rcResult),
      rcNumericHint: rcResult.numericDifficultyHint ?? null,
      ...xdc1Candidate ? { xdc1Candidate } : {}
    };
  }
  function roxyUnquantizedNumeric(result) {
    const raw = result?.debug?.finalNumeric;
    if (raw !== null && raw !== void 0 && raw !== "") {
      const value = Number(raw);
      if (Number.isFinite(value)) return value;
    }
    return resultNumericValue(result);
  }
  function debugStatValue(result, name) {
    const raw = result?.debug?.stats?.[name];
    if (raw === null || raw === void 0) return null;
    const value = Number(raw);
    return Number.isFinite(value) ? value : null;
  }
  function debugReferenceValue(result, name) {
    const raw = result?.debug?.meta?.references?.[name];
    if (raw === null || raw === void 0) return null;
    const value = Number(raw);
    return Number.isFinite(value) ? value : null;
  }
  function shouldEvaluateAzusaRcPreference(roxyResult) {
    if (!canUseRcResult(roxyResult)) {
      return false;
    }
    const roxyNumeric = roxyUnquantizedNumeric(roxyResult);
    const azusaReference = debugReferenceValue(roxyResult, "Azusa");
    const handBias = debugStatValue(roxyResult, "handBias");
    const anchorRate = debugStatValue(roxyResult, "anchorRate");
    if (roxyNumeric == null || azusaReference == null) {
      return false;
    }
    const delta = azusaReference - roxyNumeric;
    const balancedHandCandidate = handBias != null && handBias <= AZUSA_RC_PREFERENCE.balancedHandScreenMaxBias && delta >= AZUSA_RC_PREFERENCE.azusaHigherScreenMinDelta;
    const anchorHeavyCandidate = anchorRate != null && anchorRate >= AZUSA_RC_PREFERENCE.anchorHeavyScreenMinRate && delta <= AZUSA_RC_PREFERENCE.azusaLowerScreenMaxDelta;
    const crossingCandidate = roxyNumeric >= 11 && azusaReference < 11;
    return balancedHandCandidate || anchorHeavyCandidate || crossingCandidate;
  }
  function shouldPreferAzusaRcResult(roxyResult, azusaResult) {
    if (!canUseRcResult(roxyResult) || !canUseRcResult(azusaResult)) {
      return false;
    }
    const roxyNumeric = roxyUnquantizedNumeric(roxyResult);
    const azusaNumeric = resultNumericValue(azusaResult);
    const handBias = debugStatValue(roxyResult, "handBias");
    const anchorRate = debugStatValue(roxyResult, "anchorRate");
    if (roxyNumeric == null || azusaNumeric == null) {
      return false;
    }
    const delta = azusaNumeric - roxyNumeric;
    const balancedHandAzusaLift = handBias != null && handBias <= AZUSA_RC_PREFERENCE.balancedHandMaxBias && delta >= AZUSA_RC_PREFERENCE.azusaHigherMinDelta;
    const anchorHeavyRoxyDamp = anchorRate != null && anchorRate >= AZUSA_RC_PREFERENCE.anchorHeavyMinRate && delta <= AZUSA_RC_PREFERENCE.azusaLowerMaxDelta;
    const crossingLift = roxyNumeric >= 11 && azusaNumeric < 11;
    return balancedHandAzusaLift || anchorHeavyRoxyDamp || crossingLift;
  }
  function runMixedEstimatorFromText(osuText, options = {}, parsed = null) {
    const sunnyBaseline = options.precomputedSunnyResult || runSunnyEstimatorFromText(osuText, options, parsed);
    let actualAlgorithm = "Sunny";
    const columnCount2 = Number(sunnyBaseline.columnCount);
    if (!Number.isFinite(columnCount2) || !MIXED_SUPPORTED_KEYS.has(columnCount2)) {
      return {
        ...sunnyBaseline,
        mixedCompanellaPlan: null,
        actualEstimatorAlgorithm: actualAlgorithm
      };
    }
    const { inEnabled, hoEnabled } = parseCvtFlags(options.cvtFlag);
    const hasExplicitOd = options.odFlag !== null && options.odFlag !== void 0;
    const mixedModeTag = hoEnabled ? "RC" : modeTagFromLnRatio(Number(sunnyBaseline.lnRatio));
    const sunnyParts = splitDifficultyParts(sunnyBaseline.estDiff);
    const lnRatio = Number(sunnyBaseline.lnRatio);
    const calibratedHalves = calibrateTableHalves({
      columnCount: columnCount2,
      star: Number(sunnyBaseline.star),
      rate: Number(options.speedRate ?? 1) || 1,
      lnRatio,
      extendedEstimationRange: options.extendedEstimationRange === true
    });
    const lnDifficulty = calibratedHalves?.ln?.label ?? sunnyParts.ln;
    if (mixedModeTag === "RC" && columnCount2 !== 4) {
      if (!calibratedHalves?.rc) {
        return {
          ...sunnyBaseline,
          mixedCompanellaPlan: null,
          actualEstimatorAlgorithm: actualAlgorithm
        };
      }
      return {
        ...sunnyBaseline,
        estDiff: calibratedHalves.rc.label,
        numericDifficulty: calibratedHalves.rc.inRange ? Number(calibratedHalves.rc.level.toFixed(2)) : null,
        numericDifficultyHint: null,
        mixedCompanellaPlan: null,
        actualEstimatorAlgorithm: "Polaris"
      };
    }
    let selectedRework = sunnyBaseline;
    let estDiff3 = sunnyBaseline.estDiff;
    let numericDifficulty = sunnyBaseline.numericDifficulty;
    let numericDifficultyHint = sunnyBaseline.numericDifficultyHint;
    let companellaPlan = null;
    if (mixedModeTag === "RC") {
      const roxyResult = tryRunRoxyFallback(osuText, {
        ...options,
        precomputedSunnyResult: sunnyBaseline,
        includeReferenceResults: true
      }, parsed);
      if (canUseRcResult(roxyResult)) {
        selectedRework = roxyResult;
        actualAlgorithm = "Roxy";
        estDiff3 = roxyResult.estDiff;
        numericDifficulty = roxyResult.numericDifficulty;
        numericDifficultyHint = roxyResult.numericDifficultyHint;
        if (!inEnabled && !hasExplicitOd && shouldEvaluateAzusaRcPreference(roxyResult)) {
          const azusaResult = tryRunAzusaFallback(osuText, {
            ...options,
            forceSunnyReferenceHo: false,
            precomputedSunnyResult: sunnyBaseline,
            precomputedDanielResult: roxyResult?.debug?.meta?.referenceDanielResult || null
          }, parsed);
          if (shouldPreferAzusaRcResult(roxyResult, azusaResult)) {
            selectedRework = azusaResult;
            actualAlgorithm = "Azusa";
            estDiff3 = azusaResult.estDiff;
            numericDifficulty = azusaResult.numericDifficulty;
            numericDifficultyHint = azusaResult.numericDifficultyHint;
          }
        }
        if (actualAlgorithm === "Roxy" && !inEnabled && !hasExplicitOd) {
          const resolvedRc = resolveRoxyXdc1RcOutcome(osuText, options, parsed, roxyResult);
          if (resolvedRc) {
            selectedRework = resolvedRc.selectedRework;
            actualAlgorithm = resolvedRc.actualAlgorithm;
            estDiff3 = resolvedRc.estDiff;
            numericDifficulty = resolvedRc.numericDifficulty;
            numericDifficultyHint = resolvedRc.numericDifficultyHint;
          }
        }
      } else if (!inEnabled) {
        const azusaResult = tryRunAzusaFallback(osuText, {
          ...options,
          forceSunnyReferenceHo: false,
          precomputedSunnyResult: sunnyBaseline,
          precomputedDanielResult: roxyResult?.debug?.meta?.referenceDanielResult || null
        }, parsed);
        if (canUseRcResult(azusaResult)) {
          selectedRework = azusaResult;
          actualAlgorithm = "Azusa";
          estDiff3 = azusaResult.estDiff;
          numericDifficulty = azusaResult.numericDifficulty;
          numericDifficultyHint = azusaResult.numericDifficultyHint;
          if (Number(sunnyBaseline.star) < LOW_BAND_COMPANELLA_STAR_MAX) {
            let xdc1Candidate = null;
            const azusaNumeric = resultNumericValue(azusaResult);
            if (!hasExplicitOd && Number.isFinite(azusaNumeric) && azusaNumeric < RC_FUSION_LOW_BAND_MAX && !hasActiveMarathonCorrection(options, azusaNumeric)) {
              const xdc1Preview = tryRunXdc1Fallback(osuText, { ...options, withGraph: false }, parsed);
              if (canUseXdc1RcResult(xdc1Preview)) {
                xdc1Candidate = {
                  estDiff: xdc1Preview.estDiff,
                  numericDifficulty: xdc1Preview.numericDifficulty,
                  numericDifficultyHint: xdc1Preview.numericDifficultyHint
                };
              }
            }
            companellaPlan = buildLowBandCompanellaPlan(
              azusaResult,
              lnRatio,
              lnDifficulty,
              "azusa",
              xdc1Candidate
            );
          } else if (!hasExplicitOd) {
            const highFused = resolveHighAzusaXdc1RcOutcome(osuText, options, parsed, azusaResult);
            if (highFused) {
              selectedRework = highFused.selectedRework;
              actualAlgorithm = highFused.actualAlgorithm;
              estDiff3 = highFused.estDiff;
              numericDifficulty = highFused.numericDifficulty;
              numericDifficultyHint = highFused.numericDifficultyHint;
            }
          }
        } else {
          const danielResult = roxyResult?.debug?.meta?.referenceDanielResult || tryRunDanielFallback(osuText, options, parsed);
          const canUseDaniel = danielResult && Number(danielResult.columnCount) === 4 && !isDanielTooLowDifficulty(danielResult.estDiff);
          if (canUseDaniel) {
            selectedRework = danielResult;
            actualAlgorithm = "Daniel";
            estDiff3 = danielResult.estDiff;
            numericDifficulty = danielResult.numericDifficulty;
            numericDifficultyHint = danielResult.numericDifficultyHint;
          }
        }
      }
    } else {
      let rcDifficulty = sunnyParts.rc;
      let rcNumericDifficulty = sunnyBaseline.numericDifficulty;
      let rcNumericDifficultyHint = sunnyBaseline.numericDifficultyHint;
      if (columnCount2 === 4) {
        if (Number(sunnyBaseline.star) < LOW_BAND_COMPANELLA_STAR_MAX) {
          const azusaResult = tryRunAzusaFallback(osuText, {
            ...options,
            forceSunnyReferenceHo: false,
            precomputedSunnyResult: sunnyBaseline
          }, parsed);
          if (canUseRcResult(azusaResult)) {
            rcDifficulty = azusaResult.estDiff;
            rcNumericDifficulty = azusaResult.numericDifficulty;
            rcNumericDifficultyHint = azusaResult.numericDifficultyHint;
            actualAlgorithm = "Azusa";
            companellaPlan = buildLowBandCompanellaPlan(azusaResult, lnRatio, lnDifficulty, "companella");
          } else {
            companellaPlan = {
              lnRatio,
              lnDifficulty
            };
            actualAlgorithm = "Companella";
          }
        } else {
          const danielResult = tryRunDanielFallback(osuText, options, parsed);
          const canUseDaniel = danielResult && Number(danielResult.columnCount) === 4 && !isDanielTooLowDifficulty(danielResult.estDiff);
          if (canUseDaniel) {
            rcDifficulty = danielResult.estDiff;
            rcNumericDifficulty = danielResult.numericDifficulty;
            rcNumericDifficultyHint = danielResult.numericDifficultyHint;
            actualAlgorithm = "Daniel";
          }
        }
      } else if (calibratedHalves?.rc) {
        rcDifficulty = calibratedHalves.rc.label;
        rcNumericDifficulty = calibratedHalves.rc.inRange ? Number(calibratedHalves.rc.level.toFixed(2)) : null;
        rcNumericDifficultyHint = null;
        actualAlgorithm = "Polaris";
      }
      estDiff3 = composeDifficultyFromRcLn(rcDifficulty, lnDifficulty, lnRatio);
      numericDifficulty = rcNumericDifficulty;
      numericDifficultyHint = rcNumericDifficultyHint;
    }
    const normalizedLnRatio = Number(selectedRework.lnRatio);
    const forcedLnRatio = hoEnabled ? 0 : normalizedLnRatio;
    return {
      ...selectedRework,
      lnRatio: Number.isFinite(forcedLnRatio) ? forcedLnRatio : 0,
      estDiff: estDiff3,
      numericDifficulty,
      numericDifficultyHint,
      mixedCompanellaPlan: companellaPlan,
      actualEstimatorAlgorithm: actualAlgorithm
    };
  }
  function applyCompanellaToMixedResult(mixedResult, companellaResult) {
    const plan = mixedResult?.mixedCompanellaPlan;
    if (!plan) {
      return mixedResult;
    }
    if (plan.fuseRc) {
      const rcNumeric = Number(plan.rcNumeric);
      const companellaNumeric = Number(companellaResult?.numericDifficulty);
      if (!Number.isFinite(rcNumeric) || !Number.isFinite(companellaNumeric)) {
        return mixedResult;
      }
      if (rcNumeric >= RC_FUSION_LOW_BAND_MAX) {
        if (plan.onDisagree === "companella") {
          return {
            ...mixedResult,
            estDiff: composeDifficultyFromRcLn(
              companellaResult.estDiff,
              plan.lnDifficulty,
              plan.lnRatio
            ),
            numericDifficulty: companellaResult.numericDifficulty,
            numericDifficultyHint: companellaResult.numericDifficultyHint,
            mixedCompanellaPlan: null,
            // 胶囊来源：数值确实换成了 Companella 的结果。
            companellaCapsule: "Companella"
          };
        }
        return mixedResult;
      }
      const weight = RC_AZUSA_COMPANELLA_FUSION_WEIGHT;
      const fused = Number((rcNumeric * weight + companellaNumeric * (1 - weight)).toFixed(2));
      const xdc1Candidate = plan.xdc1Candidate;
      const xdc1Numeric = resultNumericValue(xdc1Candidate);
      if (xdc1Candidate && isDeltaAtLeast(xdc1Numeric - fused, XDC1_RC_OVERRIDE_MIN_DELTA)) {
        return {
          ...mixedResult,
          estDiff: composeDifficultyFromRcLn(
            xdc1Candidate.estDiff,
            plan.lnDifficulty,
            plan.lnRatio
          ),
          numericDifficulty: xdc1Candidate.numericDifficulty,
          numericDifficultyHint: xdc1Candidate.numericDifficultyHint,
          mixedCompanellaPlan: null,
          actualEstimatorAlgorithm: "XDC1",
          // 胶囊来源：低难融合后仍显著低于 XDC1（≥0.50），兜底改用 XDC1。
          companellaCapsule: "XDC1"
        };
      }
      return {
        ...mixedResult,
        estDiff: composeDifficultyFromRcLn(
          numericToRcLabel(fused),
          plan.lnDifficulty,
          plan.lnRatio
        ),
        numericDifficulty: fused,
        numericDifficultyHint: null,
        mixedCompanellaPlan: null,
        // 胶囊来源：低难段的 0.5/0.5 融合——数值由 Azusa 与 Companella 共同决定。
        companellaCapsule: "Azusa+Companella"
      };
    }
    return {
      ...mixedResult,
      estDiff: composeDifficultyFromRcLn(
        companellaResult.estDiff,
        plan.lnDifficulty,
        plan.lnRatio
      ),
      numericDifficulty: companellaResult.numericDifficulty,
      numericDifficultyHint: companellaResult.numericDifficultyHint,
      mixedCompanellaPlan: null,
      // 胶囊来源：无 fuseRc 计划（Azusa 不可用）时整体采用 Companella。
      companellaCapsule: "Companella"
    };
  }

  // build/mma/ManiaMapAnalyser by Leo_Black/js/estimator/proj7k/engine.js
  var PARAMS = Object.freeze({
    eps_rc: 0.04,
    eps_ln: 0.05,
    eps_total_ln_slope: 0.01,
    beta: 6,
    N0: 150,
    theta_min: 0.01,
    theta_max: 1e3,
    theta_tol: 1e-9,
    l_min: 0.1,
    row_tol: 1e-3,
    ln_context_holds: 2,
    delta_h: 0.05,
    k_same: 1.75,
    v_lim: 30,
    v_pow: 4,
    v_gain: 1.5,
    jack_hz: 13,
    jack_pow: 8,
    jack_gain: 1,
    j_clip: 16,
    delta_floor: 0.02,
    delta_0: 0.04,
    delta_0_rel: 0.5,
    delta_0_window: 2,
    k_ring_mid: 1,
    k_mid_idx: 0.7,
    k_ring_idx: 0.5,
    k_thumb_idx: 0.5,
    k_thumb_other: 0.3,
    k_scale: 1,
    k_cross: 0.2,
    chi_0: 0.15,
    w_rel: 0.7,
    v_cap: Infinity,
    T_c: 4,
    U_max: 4,
    alpha_r: 1,
    b: 0.15,
    rhythm_horizon: 12,
    tau_h: 4,
    gamma: 2,
    burst_kappa: 0.6,
    burst_window: 8,
    burst_tau: 1,
    burst_N0: 60,
    // §8.3 skill costs (ADR-0056); only the defaults of the Python engine are ported
    speed_tau: 1.5,
    stamina_sustain: 20,
    stamina_rest: 0.6,
    umbrella_level: 1.05,
    stamina_chord_floor: 0.4,
    stamina_chord_span: 1.5,
    tech_floor: 0.25,
    tech_hand_irr: 0.7,
    tech_ratio_tol: 0.12,
    tech_max_gap: 1,
    tech_div_lo: 1,
    tech_div_span: 2,
    tech_div_w: 1,
    inverse_h_ref: 2,
    inverse_pow: 2,
    release_floor: 0.2,
    release_ell: 0.3,
    r_lo: 0.26,
    r_hi: 0.42,
    k_hi: 2.5,
    u_lo: 0.5,
    u_hi: 2.5,
    h_ref: 3
  });
  var STAR_A = 0.35061692407081574;
  var STAR_B = 0.7563906685450623;
  var SKILL_SCALE = Object.freeze({
    rc_jack: [0.4966972323519079, 0.8033975307437226],
    rc_tech: [0.7582764177294805, 0.5949991636969195],
    rc_speed: [0.39654452985789646, 0.7933308739078072],
    rc_stamina: [0.7164813615327359, 0.6921153938852171],
    ln_general: [0.30861008527796946, 0.8089341834249038],
    ln_tech: [0.7537352649078002, 0.6855909798750277],
    ln_inverse: [0.5936706615058907, 0.6461171119947136],
    ln_release: [1.5026260041888677, 0.5664022723462133]
  });
  var SKILL_EXPECT = Object.freeze({
    rc_jack: [-0.13263861254207368, 1.010469691127703],
    rc_tech: [0.31230412834018784, 0.7619881572052272],
    rc_speed: [-0.23491667482045256, 1.0534694661923347],
    rc_stamina: [-0.17196096898845814, 1.0250211109356844],
    ln_general: [-0.1632286412979236, 1.0647392277607566],
    ln_tech: [0.031199583234101574, 0.9715814009191315],
    ln_inverse: [-0.23790125524209876, 0.9983487819102551],
    ln_release: [0.28313587947298663, 0.729949832564748]
  });
  var SKILLS = Object.freeze([
    "rc_jack",
    "rc_tech",
    "rc_speed",
    "rc_stamina",
    "ln_general",
    "ln_tech",
    "ln_inverse",
    "ln_release"
  ]);
  var RC_COUNT = 4;
  var FINGER = ["ring", "mid", "idx", "thumb", "idx", "mid", "ring"];
  var SIDE = [0, 0, 0, null, 1, 1, 1];
  function starsOf(D) {
    return D > 0 ? STAR_A * Math.pow(D, STAR_B) : 0;
  }
  function skillStarsOf(skill, D) {
    const [a, b] = SKILL_SCALE[skill];
    return D > 0 ? a * Math.pow(D, b) : 0;
  }
  function skillLevel(skill, stars, totalStars) {
    const [la, b] = SKILL_EXPECT[skill];
    const e = totalStars > 0 ? Math.exp(la + b * Math.log(totalStars)) : 0;
    return e > 0 ? stars / e : 0;
  }
  function handOf(thumb) {
    return SIDE.map((s) => s === null ? thumb : s);
  }
  function pairCoupling(p, f, g) {
    const key = [FINGER[f], FINGER[g]].sort().join("+");
    switch (key) {
      case "mid+ring":
        return p.k_ring_mid;
      case "idx+mid":
        return p.k_mid_idx;
      case "idx+ring":
        return p.k_ring_idx;
      case "idx+thumb":
        return p.k_thumb_idx;
      case "mid+thumb":
      case "ring+thumb":
        return p.k_thumb_other;
      default:
        return 0;
    }
  }
  function kappaMatrix(p, thumb) {
    const hand = handOf(thumb);
    const k = [];
    for (let f = 0; f < 7; f += 1) {
      const row = new Float64Array(7);
      for (let g = 0; g < 7; g += 1) {
        if (f !== g && hand[f] === hand[g]) {
          row[g] = p.k_scale * pairCoupling(p, f, g);
        }
      }
      k.push(row);
    }
    return k;
  }
  function median(values) {
    const a = Float64Array.from(values).sort();
    const n = a.length;
    const m = n >> 1;
    return n % 2 ? a[m] : 0.5 * (a[m - 1] + a[m]);
  }
  function lowerBound2(arr, x) {
    let lo = 0;
    let hi = arr.length;
    while (lo < hi) {
      const mid = lo + hi >> 1;
      if (arr[mid] < x) lo = mid + 1;
      else hi = mid;
    }
    return lo;
  }
  function smoothstep(z) {
    const c = z < 0 ? 0 : z > 1 ? 1 : z;
    return c * c * (3 - 2 * c);
  }
  function preprocess(notes, p = PARAMS) {
    const objs = notes.map(([c, t, e]) => [c, t, e !== null && e !== void 0 && e - t >= p.l_min ? e : null]);
    objs.sort((a, b) => a[1] - b[1] || a[0] - b[0]);
    const raw = [];
    objs.forEach(([c, t, e], k) => {
      raw.push([t, c, 0, k]);
      if (e !== null) raw.push([e, c, 1, k]);
    });
    raw.sort((a, b) => a[0] - b[0] || a[2] - b[2] || a[1] - b[1]);
    const T = [];
    const n = raw.length;
    const row = new Int32Array(n);
    for (let i = 0; i < n; i += 1) {
      const t = raw[i][0];
      if (T.length === 0 || t - T[T.length - 1] > p.row_tol + 1e-12) T.push(t);
      row[i] = T.length - 1;
    }
    const nRows = T.length;
    const col = new Int32Array(n);
    const rel = new Uint8Array(n);
    const obj = new Int32Array(n);
    const isLn = new Uint8Array(n);
    for (let i = 0; i < n; i += 1) {
      col[i] = raw[i][1];
      rel[i] = raw[i][2];
      obj[i] = raw[i][3];
      isLn[i] = objs[obj[i]][2] !== null ? 1 : 0;
    }
    const headRow = new Int32Array(objs.length).fill(-1);
    const tailRow = new Int32Array(objs.length).fill(-1);
    for (let i = 0; i < n; i += 1) {
      (rel[i] ? tailRow : headRow)[obj[i]] = row[i];
    }
    const held = [];
    {
      const diff = [];
      for (let r = 0; r <= nRows; r += 1) diff.push(new Int32Array(7));
      objs.forEach(([c, , e], k) => {
        if (e !== null && tailRow[k] - headRow[k] > 1) {
          diff[headRow[k] + 1][c] += 1;
          diff[tailRow[k]][c] -= 1;
        }
      });
      const acc = new Int32Array(7);
      for (let r = 0; r < nRows; r += 1) {
        const hr = new Uint8Array(7);
        for (let c = 0; c < 7; c += 1) {
          acc[c] += diff[r][c];
          hr[c] = acc[c] > 0 ? 1 : 0;
        }
        held.push(hr);
      }
    }
    const h = new Float64Array(n);
    for (let i = 0; i < n; i += 1) {
      const hr = held[row[i]];
      let s = 0;
      for (let c = 0; c < 7; c += 1) s += hr[c];
      h[i] = s - hr[col[i]];
    }
    const j = new Float64Array(n);
    const lastObj = new Array(7).fill(null);
    for (let i = 0; i < n; i += 1) {
      const k = obj[i];
      if (rel[i]) {
        j[i] = 1 / (T[tailRow[k]] - T[headRow[k]]);
        continue;
      }
      const c = col[i];
      const prev = lastObj[c];
      if (prev !== null) {
        const ePrime = objs[prev][2] !== null ? T[tailRow[prev]] : T[headRow[prev]] + p.delta_h;
        j[i] = 1 / Math.max(p.delta_floor, T[row[i]] - ePrime + p.delta_h);
      }
      lastObj[c] = k;
    }
    const last = [];
    {
      const has = [];
      for (let r = 0; r < nRows; r += 1) has.push(new Uint8Array(7));
      for (let i = 0; i < n; i += 1) has[row[i]][col[i]] = 1;
      const cur = new Float64Array(7).fill(-Infinity);
      for (let r = 0; r < nRows; r += 1) {
        for (let c = 0; c < 7; c += 1) if (has[r][c]) cur[c] = T[r];
        last.push(Float64Array.from(cur));
      }
    }
    return {
      n,
      nRows,
      T,
      row,
      col,
      rel,
      obj,
      tailRow,
      isLn,
      held,
      h,
      j,
      last,
      delta0: localDelta0(T, p),
      U: rhythmSurprise(T, p)
    };
  }
  function localDelta0(T, p) {
    const n = T.length;
    const iv = new Float64Array(n);
    for (let r = 0; r < n; r += 1) iv[r] = r === 0 ? 1 : T[r] - T[r - 1];
    const out = new Float64Array(n);
    for (let r = 0; r < n; r += 1) {
      if (r === 0) {
        out[r] = p.delta_0;
        continue;
      }
      const lo = Math.max(lowerBound2(T, T[r] - p.delta_0_window), 1);
      out[r] = p.delta_0_rel * median(iv.subarray(lo, r + 1));
    }
    return out;
  }
  function rhythmSurprise(T, p) {
    const n = T.length;
    const U = new Float64Array(n);
    if (n < 2) return U;
    const ell = new Float64Array(n);
    for (let r = 1; r < n; r += 1) ell[r] = Math.log2(T[r] - T[r - 1]);
    const floor = p.alpha_r * Math.pow(2, -p.U_max);
    const twoB2 = 2 * p.b * p.b;
    let lo = 1;
    for (let r = 1; r < n; r += 1) {
      while (lo < r && T[r] - T[lo] > p.rhythm_horizon * p.T_c) lo += 1;
      let rho;
      if (lo < r) {
        let num = 0;
        let ws = 0;
        for (let q = lo; q < r; q += 1) {
          const w = Math.exp(-(T[r] - T[q]) / p.T_c);
          const dl = ell[r] - ell[q];
          num += w * Math.exp(-(dl * dl) / twoB2);
          ws += w;
        }
        rho = (num + floor) / (ws + p.alpha_r);
      } else {
        rho = floor / p.alpha_r;
      }
      U[r] = Math.min(p.U_max, -Math.log2(rho));
    }
    return U;
  }
  function psi(dt, d0) {
    return Number.isFinite(dt) ? dt / (dt * dt + d0 * d0) : 0;
  }
  function rise(x, lim, power, gain) {
    const z = Math.pow(x / lim, power);
    return 1 + gain * (Number.isFinite(z) ? z / (1 + z) : 1);
  }
  function accumulate(ev, hand, v, p, tau) {
    const vg = v.map((x) => Math.pow(x, p.gamma));
    const Eh = [0, 0];
    const th = [NaN, NaN];
    const out = new Float64Array(ev.n);
    let i0 = 0;
    while (i0 < ev.n) {
      const r = ev.row[i0];
      let i1 = i0;
      while (i1 < ev.n && ev.row[i1] === r) i1 += 1;
      const Tr = ev.T[r];
      const handIn = [0, 0];
      const hit = [false, false];
      for (let i = i0; i < i1; i += 1) {
        const hh = hand[ev.col[i]];
        handIn[hh] += vg[i];
        hit[hh] = true;
      }
      for (let hh = 0; hh < 2; hh += 1) {
        if (hit[hh]) {
          const phi = Number.isNaN(th[hh]) ? 0 : Math.exp(-(Tr - th[hh]) / tau);
          Eh[hh] = Eh[hh] * phi + (1 - phi) * handIn[hh];
          th[hh] = Tr;
        }
      }
      for (let i = i0; i < i1; i += 1) out[i] = Eh[hand[ev.col[i]]];
      i0 = i1;
    }
    return out;
  }
  function handDemand(ev, thumb, p) {
    const hand = handOf(thumb);
    const K = kappaMatrix(p, thumb);
    const { n, nRows, T, row, col, rel, j, held, delta0 } = ev;
    const lastPrev = [new Float64Array(7).fill(-Infinity)];
    for (let r = 1; r < nRows; r += 1) lastPrev.push(ev.last[r - 1]);
    const Psi = [];
    const lastHand = [];
    for (let r = 0; r < nRows; r += 1) {
      const ps = new Float64Array(7);
      const lh = [-Infinity, -Infinity];
      for (let c = 0; c < 7; c += 1) {
        ps[c] = psi(T[r] - lastPrev[r][c], delta0[r]);
        if (lastPrev[r][c] > lh[hand[c]]) lh[hand[c]] = lastPrev[r][c];
      }
      Psi.push(ps);
      lastHand.push(lh);
    }
    const v = new Float64Array(n);
    const vSame = new Float64Array(n);
    const vRate = new Float64Array(n);
    const rr = new Float64Array(n);
    for (let i = 0; i < n; i += 1) {
      const ri = row[i];
      const Kc = K[col[i]];
      let x = 0;
      let hc = 0;
      for (let c = 0; c < 7; c += 1) {
        x += Kc[c] * Psi[ri][c];
        hc += Kc[c] * held[ri][c];
      }
      const o = p.k_cross * psi(T[ri] - lastHand[ri][1 - hand[col[i]]], delta0[ri]);
      const cc = 1 + p.chi_0 * hc;
      const isRel = rel[i] === 1;
      const omega = isRel ? p.w_rel : 1;
      const kj = isRel ? 1 : p.k_same;
      const jj = isRel ? j[i] : Math.min(j[i], p.j_clip);
      const v0 = omega * (kj * jj + x + o) * cc;
      const rs = rise(v0, p.v_lim, p.v_pow, p.v_gain);
      const mini = isRel ? 0 : p.k_same * jj * (rise(jj, p.jack_hz, p.jack_pow, p.jack_gain) - 1) * cc;
      v[i] = Math.min(v0 * rs, p.v_cap) + mini;
      vSame[i] = omega * kj * jj * cc * rs + mini;
      vRate[i] = omega * (x + o) * cc * rs;
      const jxo = j[i] + x + o;
      rr[i] = jxo > 0 ? j[i] / jxo : 0;
    }
    const d = accumulate(ev, hand, v, p, p.tau_h).map((e) => Math.pow(e, 1 / p.gamma));
    const dBurst = p.burst_kappa > 0 ? accumulate(ev, hand, v, p, p.burst_tau).map((e) => Math.pow(e, 1 / p.gamma)) : d;
    return { thumb, hand, v, d, dBurst, r: rr, vSame, vRate };
  }
  function lossAt(lnd, lnTheta, beta) {
    return 1 / (1 + Math.exp(-beta * (lnd - lnTheta)));
  }
  function solve(lnd, w, eps, N0, p, from = 0, to = lnd.length) {
    let W = 0;
    let Wpos = 0;
    for (let i = from; i < to; i += 1) {
      const wi = w ? w[i] : 1;
      W += wi;
      if (lnd[i] > -Infinity) Wpos += wi;
    }
    const target = eps * (W + N0);
    if (Wpos <= target) return 0;
    let lo = Math.log(p.theta_min);
    let hi = Math.log(p.theta_max);
    const g = (lt) => {
      let s = 0;
      for (let i = from; i < to; i += 1) {
        const wi = w ? w[i] : 1;
        if (wi !== 0) s += wi * lossAt(lnd[i], lt, p.beta);
      }
      return s - target;
    };
    if (g(lo) <= 0) return p.theta_min;
    if (g(hi) >= 0) return p.theta_max;
    while (hi - lo > p.theta_tol) {
      const mid = 0.5 * (lo + hi);
      if (g(mid) > 0) lo = mid;
      else hi = mid;
    }
    return Math.exp(0.5 * (lo + hi));
  }
  function burst(ev, dem, D, eps, p) {
    if (p.burst_kappa <= 0 || D <= 0) return 0;
    const lnd = dem.dBurst.map((x) => Math.log(x));
    const tEv = new Float64Array(ev.n);
    for (let i = 0; i < ev.n; i += 1) tEv[i] = ev.T[ev.row[i]];
    const T0 = ev.T[0];
    const step = p.burst_window / 4;
    const count = Math.max(0, Math.ceil((ev.T[ev.nRows - 1] + 1e-9 - T0) / step));
    let best = 0;
    for (let s = 0; s < count; s += 1) {
      const t0 = T0 + s * step;
      const from = lowerBound2(tEv, t0);
      const to = lowerBound2(tEv, t0 + p.burst_window);
      if (to > from) best = Math.max(best, solve(lnd, null, eps, p.burst_N0, p, from, to));
    }
    return p.burst_kappa * best;
  }
  function lnContext(ev, p) {
    const out = new Float64Array(ev.n);
    for (let i = 0; i < ev.n; i += 1) {
      out[i] = Math.max(ev.isLn[i], Math.min(1, ev.h[i] / p.ln_context_holds));
    }
    return out;
  }
  function memberships(ev, dem, p) {
    const { n, nRows, row, col, rel } = ev;
    const lam = lnContext(ev, p);
    const hand = dem.hand;
    const size = new Float64Array(2 * nRows);
    for (let i = 0; i < n; i += 1) size[row[i] * 2 + hand[col[i]]] += 1;
    const pressRow = new Uint8Array(nRows);
    for (let i = 0; i < n; i += 1) if (!rel[i]) pressRow[row[i]] = 1;
    const w = [];
    const a = [];
    for (let i = 0; i < n; i += 1) {
      const qJack = smoothstep((dem.r[i] - p.r_lo) / (p.r_hi - p.r_lo));
      const qChord = smoothstep((size[row[i] * 2 + hand[col[i]]] - 1) / (p.k_hi - 1));
      const qRhythm = smoothstep((ev.U[row[i]] - p.u_lo) / (p.u_hi - p.u_lo));
      const qInverse = rel[i] ? 0 : Math.min(1, ev.h[i] / p.h_ref);
      const tr = ev.tailRow[ev.obj[i]];
      const qRelease = ev.isLn[i] && tr >= 0 && !pressRow[tr] ? 1 : 0;
      const unit = [
        qJack,
        qRhythm,
        (1 - qJack) * (1 - qChord),
        (1 - qJack) * qChord,
        1 - Math.max(qRhythm, qInverse, qRelease),
        qRhythm,
        qInverse,
        qRelease
      ];
      const rcSum = unit[0] + unit[1] + unit[2] + unit[3];
      const lnSum4 = unit[4] + unit[5] + unit[6] + unit[7];
      const wi = new Float64Array(8);
      const ai = new Float64Array(8);
      for (let k = 0; k < 8; k += 1) {
        const fam = k < RC_COUNT ? 1 - lam[i] : lam[i];
        wi[k] = unit[k] * fam;
        ai[k] = wi[k] / (k < RC_COUNT ? rcSum : lnSum4);
      }
      w.push(wi);
      a.push(ai);
    }
    return { w, a };
  }
  function dominance(a, lnd, D, p) {
    const n = lnd.length;
    const s = new Float64Array(n);
    let total = 0;
    const lt = D > 0 ? Math.log(D) : -Infinity;
    for (let i = 0; i < n; i += 1) {
      const pl = D > 0 ? lossAt(lnd[i], lt, p.beta) : lnd[i] > -Infinity ? 1 : 0;
      s[i] = pl * (1 - pl);
      total += s[i];
    }
    const pi = new Float64Array(8);
    for (let i = 0; i < n; i += 1) {
      const si = total > 0 ? s[i] / total : 1 / n;
      for (let k = 0; k < 8; k += 1) pi[k] += a[i][k] * si;
    }
    return pi;
  }
  var CARRIED_RATIOS = [1, 2, 0.5, 3, 1 / 3, 4, 0.25, 1.5, 2 / 3];
  var GAP_CLASSES = [1, 2, 0.5, 1.5, 1 / 3, 2 / 3, 0.75, 4 / 3, 4, 0.25];
  var GAP_CLASS_SHARE = 0.1;
  var DIVERSITY_WINDOW_S = 1;
  function upperBound2(arr, x) {
    let lo = 0;
    let hi = arr.length;
    while (lo < hi) {
      const mid = lo + hi >> 1;
      if (arr[mid] <= x) lo = mid + 1;
      else hi = mid;
    }
    return lo;
  }
  function pressRows(ev, keep = () => true) {
    const rows = [];
    for (let i = 0; i < ev.n; i += 1) {
      if (!ev.rel[i] && keep(i) && (rows.length === 0 || ev.row[i] > rows[rows.length - 1])) rows.push(ev.row[i]);
    }
    return rows;
  }
  function nearClass(ratio, classes, tol) {
    for (let c = 0; c < classes.length; c += 1) {
      if (Math.abs(ratio - classes[c]) <= tol * classes[c]) return c;
    }
    return -1;
  }
  function snapDiversity(ev, p) {
    const out = new Float64Array(ev.n);
    const rows = pressRows(ev);
    if (rows.length < 3) return out;
    const t = rows.map((r) => ev.T[r]);
    const gaps = [];
    for (let k = 1; k < t.length; k += 1) gaps.push(t[k] - t[k - 1]);
    const div = new Float64Array(ev.nRows);
    for (let k = 0; k < rows.length; k += 1) {
      const lo = lowerBound2(t, t[k] - DIVERSITY_WINDOW_S);
      const hi = upperBound2(t, t[k] + DIVERSITY_WINDOW_S);
      const g = gaps.slice(Math.max(lo, 0), Math.max(hi - 1, 0)).filter((x) => x > 0);
      if (g.length < 4) continue;
      const med = median(g);
      const counts = /* @__PURE__ */ new Map();
      for (const x of g) {
        const cls = nearClass(x / med, GAP_CLASSES, p.tech_ratio_tol);
        counts.set(cls, (counts.get(cls) || 0) + 1);
      }
      let d = 0;
      for (const c of counts.values()) if (c / g.length >= GAP_CLASS_SHARE) d += 1;
      div[rows[k]] = d;
    }
    for (let i = 0; i < ev.n; i += 1) out[i] = div[ev.row[i]];
    return out;
  }
  function handIrregular(ev, hand, p) {
    const out = new Float64Array(ev.n);
    for (let hh = 0; hh < 2; hh += 1) {
      const rows = pressRows(ev, (i) => hand[ev.col[i]] === hh);
      if (rows.length < 3) continue;
      const badOfRow = new Uint8Array(ev.nRows);
      for (let k = 2; k < rows.length; k += 1) {
        const g0 = ev.T[rows[k - 1]] - ev.T[rows[k - 2]];
        const g1 = ev.T[rows[k]] - ev.T[rows[k - 1]];
        const ok = g0 > 0 && g1 > 0 && g1 <= p.tech_max_gap;
        if (ok && nearClass(g1 / g0, CARRIED_RATIOS, p.tech_ratio_tol) < 0) badOfRow[rows[k]] = 1;
      }
      for (let i = 0; i < ev.n; i += 1) {
        if (!ev.rel[i] && hand[ev.col[i]] === hh) out[i] = badOfRow[ev.row[i]];
      }
    }
    return out;
  }
  function runSinceRest(ev, hand, p) {
    const out = new Float64Array(ev.n);
    const start = [NaN, NaN];
    const last = [NaN, NaN];
    for (let i = 0; i < ev.n; i += 1) {
      const hh = hand[ev.col[i]];
      const t = ev.T[ev.row[i]];
      if (Number.isNaN(last[hh]) || t - last[hh] > p.stamina_rest) start[hh] = t;
      last[hh] = t;
      out[i] = t - start[hh];
    }
    return out;
  }
  function skillCosts(ev, dem, p) {
    const { n, nRows, row, rel } = ev;
    const lam = lnContext(ev, p);
    const qHand = handIrregular(ev, dem.hand, p);
    const div = snapDiversity(ev, p);
    const run = runSinceRest(ev, dem.hand, p);
    const pressCount = new Float64Array(nRows);
    for (let i = 0; i < n; i += 1) if (!rel[i]) pressCount[row[i]] += 1;
    const headRow = new Int32Array(ev.tailRow.length).fill(-1);
    for (let i = 0; i < n; i += 1) if (!rel[i]) headRow[ev.obj[i]] = row[i];
    const costs = {};
    for (const k of SKILLS) costs[k] = new Float64Array(n);
    for (let i = 0; i < n; i += 1) {
      const rc = 1 - lam[i];
      const v = dem.v[i];
      const qU = smoothstep((ev.U[row[i]] - p.u_lo) / (p.u_hi - p.u_lo));
      const qH = p.tech_hand_irr * qHand[i];
      const qDiv = Math.min(1, Math.max(0, (div[i] - p.tech_div_lo) / p.tech_div_span));
      const irregular = p.tech_floor + (1 - p.tech_floor) * Math.max(qU, qH, p.tech_div_w * qDiv);
      const irregularLn = p.tech_floor + (1 - p.tech_floor) * Math.max(qU, qH);
      const sustain = Math.min(1, run[i] / p.stamina_sustain);
      const chord = p.stamina_chord_floor + (1 - p.stamina_chord_floor) * Math.min(1, (pressCount[row[i]] - 1) / p.stamina_chord_span);
      const qInv = rel[i] ? 0 : Math.pow(Math.min(1, ev.h[i] / p.inverse_h_ref), p.inverse_pow);
      const tr = ev.tailRow[ev.obj[i]];
      const hasTail = ev.isLn[i] && tr >= 0;
      const isolated = hasTail && !pressCount[tr] ? 1 : 0;
      let qRel = 0;
      if (isolated) {
        const hr = headRow[ev.obj[i]];
        const ell = ev.T[tr] - ev.T[hr >= 0 ? hr : 0];
        const precise = rel[i] ? Math.min(1, p.release_ell / Math.max(ell, 1e-3)) : 0;
        qRel = p.release_floor + (1 - p.release_floor) * precise;
      }
      costs.rc_jack[i] = dem.vSame[i] * rc;
      costs.rc_tech[i] = v * irregular * rc;
      costs.rc_speed[i] = dem.vRate[i] * rc;
      costs.rc_stamina[i] = dem.vRate[i] * sustain * chord * rc;
      costs.ln_general[i] = v * lam[i];
      costs.ln_tech[i] = v * irregularLn * lam[i];
      costs.ln_inverse[i] = v * qInv * lam[i];
      costs.ln_release[i] = v * qRel * lam[i];
    }
    return costs;
  }
  function skillDemands(ev, dem, p) {
    const costs = skillCosts(ev, dem, p);
    const out = {};
    SKILLS.forEach((k, idx) => {
      const tau = k === "rc_speed" ? p.speed_tau : p.tau_h;
      const lnd = accumulate(ev, dem.hand, costs[k], p, tau).map((e) => Math.log(Math.pow(e, 1 / p.gamma)));
      out[k] = solve(lnd, null, idx < RC_COUNT ? p.eps_rc : p.eps_ln, p.N0, p);
    });
    return out;
  }
  function evaluateNotes(notes, p = PARAMS) {
    if (!notes || notes.length === 0) throw new Error("empty chart");
    const ev = preprocess(notes, p);
    const lam = lnContext(ev, p);
    let lamMean = 0;
    for (let i = 0; i < ev.n; i += 1) lamMean += lam[i];
    lamMean /= ev.n;
    const epsTotal = p.eps_rc + p.eps_total_ln_slope * lamMean;
    let best = null;
    for (const thumb of [0, 1]) {
      const dem2 = handDemand(ev, thumb, p);
      const lnd2 = dem2.d.map((x) => Math.log(x));
      const D2 = solve(lnd2, null, epsTotal, p.N0, p);
      if (best === null || D2 < best.D) best = { D: D2, dem: dem2, lnd: lnd2 };
    }
    const { dem, lnd } = best;
    const D = Math.max(best.D, burst(ev, dem, best.D, epsTotal, p));
    const totalStars = starsOf(D);
    const demands = skillDemands(ev, dem, p);
    const { w, a } = memberships(ev, dem, p);
    const pi = dominance(a, lnd, D, p);
    const lnChart = lamMean >= 0.5;
    const skills = {};
    const key = new Float64Array(SKILLS.length);
    SKILLS.forEach((k, idx) => {
      let cov = 0;
      for (let i = 0; i < ev.n; i += 1) cov += w[i][idx];
      const stars = skillStarsOf(k, demands[k]);
      const level = skillLevel(k, stars, totalStars);
      skills[k] = { D: demands[k], stars, level, coverage: cov / ev.n, dominance: pi[idx] };
      const kk = k === "ln_general" ? p.umbrella_level : level;
      key[idx] = idx < RC_COUNT !== lnChart ? kk : kk - 1e3;
    });
    const order = SKILLS.map((k, idx) => idx).sort((x, y) => key[y] - key[x] || x - y);
    return {
      thumbHand: dem.thumb === 0 ? "L" : "R",
      totalD: D,
      totalStars,
      skills,
      dominantSkill: SKILLS[order[0]],
      dominanceRank: order.map((idx) => SKILLS[idx]),
      dominanceMargin: key[order[0]] - key[order[1]],
      nEvents: ev.n
    };
  }

  // build/mma/ManiaMapAnalyser by Leo_Black/js/estimator/proj7kEstimator.js
  var PROJ7K_DAN_STARS = Object.freeze([
    ["0", 3.46],
    ["1", 3.72],
    ["2", 4.4],
    ["3", 4.76],
    ["4", 5.25],
    ["5", 5.64],
    ["6", 5.99],
    ["7", 6.28],
    ["8", 6.87],
    ["9", 7.35],
    ["10", 7.76],
    ["Gamma", 8.63],
    ["Azimuth", 9.64],
    ["Zenith", 10.88],
    ["Stellium", 12.28]
  ]);
  var LEVEL_MIN = -0.5;
  var LEVEL_MAX = PROJ7K_DAN_STARS.length - 1 + 0.5;
  function proj7kStarToLevel(star) {
    const s = Number(star);
    if (!(s > 0)) return -Infinity;
    const x = Math.log(s);
    const xs = PROJ7K_DAN_STARS.map(([, v]) => Math.log(v));
    const last = xs.length - 1;
    let i = 0;
    if (x >= xs[last]) i = last - 1;
    else if (x > xs[0]) while (xs[i + 1] <= x) i += 1;
    return i + (x - xs[i]) / (xs[i + 1] - xs[i]);
  }
  function tierOf(offset) {
    if (offset < -0.3) return "low";
    if (offset < -0.1) return "mid/low";
    if (offset <= 0.1) return "mid";
    if (offset <= 0.3) return "mid/high";
    return "high";
  }
  function proj7kLevelToLabel(level) {
    const names = PROJ7K_DAN_STARS.map(([name]) => name);
    if (!(level >= LEVEL_MIN)) return `< Regular ${names[0]} low`;
    if (level > LEVEL_MAX) return `> Regular ${names[names.length - 1]} high`;
    const n = Math.min(names.length - 1, Math.max(0, Math.round(level)));
    return `Regular ${names[n]} ${tierOf(level - n)}`;
  }
  function notesFromParsed(data, rate) {
    const notes = [];
    const { columns, noteStarts, noteEnds, noteTypes } = data;
    for (let i = 0; i < columns.length; i += 1) {
      const head = noteStarts[i] / rate / 1e3;
      const isLn = (noteTypes[i] & 128) !== 0;
      const tail = isLn ? noteEnds[i] / rate / 1e3 : null;
      notes.push([columns[i], head, tail]);
    }
    return notes;
  }
  var round = (x, digits) => Number.isFinite(x) ? Number(x.toFixed(digits)) : null;
  function runProj7kEstimatorFromText(osuText, options = {}, parsed = null) {
    const sunny = options.precomputedSunnyResult || runSunnyEstimatorFromText(osuText, options, parsed);
    const fallback = () => ({ ...sunny, actualEstimatorAlgorithm: "Sunny" });
    const cvtText = String(options.cvtFlag ?? "").toUpperCase();
    if (cvtText.includes("IN") || cvtText.includes("HO")) return fallback();
    let parser = parsed;
    if (!parser || typeof parser.getParsedData !== "function") {
      parser = new OsuFileParser(osuText);
      parser.process();
    }
    const data = parser.getParsedData();
    if (Number(data.columnCount) !== 7 || !data.columns || data.columns.length === 0) return fallback();
    const rate = Number(options.speedRate ?? 1) || 1;
    let profile;
    try {
      profile = evaluateNotes(notesFromParsed(data, rate));
    } catch {
      return fallback();
    }
    if (!Number.isFinite(profile.totalStars)) return fallback();
    const level = proj7kStarToLevel(profile.totalStars);
    const inRange = level >= LEVEL_MIN && level <= LEVEL_MAX;
    const skills = {};
    for (const k of SKILLS) {
      const s = profile.skills[k];
      skills[k] = { stars: round(s.stars, 3), level: round(s.level, 3), coverage: round(s.coverage, 4), dominance: round(s.dominance, 4) };
    }
    return {
      ...sunny,
      star: profile.totalStars,
      sunnyStar: sunny.star,
      estDiff: proj7kLevelToLabel(level),
      numericDifficulty: inRange ? round(level, 2) : null,
      numericDifficultyHint: null,
      actualEstimatorAlgorithm: "Proj7k",
      debug: {
        rate,
        proj7kStars: round(profile.totalStars, 4),
        proj7kD: round(profile.totalD, 4),
        level: Number.isFinite(level) ? round(level, 4) : null,
        thumbHand: profile.thumbHand,
        dominantSkill: profile.dominantSkill,
        dominanceMargin: round(profile.dominanceMargin, 4),
        skills
      }
    };
  }

  // build/mma/ManiaMapAnalyser by Leo_Black/js/rework/sunnyWindowAlgorithm.js
  function stepInterp3(newX, oldX, oldVals) {
    const out = new Float64Array(newX.length);
    let idx = 0;
    for (let i = 0; i < newX.length; i += 1) {
      const x = newX[i];
      while (idx + 1 < oldX.length && oldX[idx + 1] <= x) {
        idx += 1;
      }
      const clamped = Math.max(0, Math.min(idx, oldVals.length - 1));
      out[i] = oldVals[clamped];
    }
    return out;
  }
  function preprocessFile2(osuText, speedRate, odFlag, cvtFlag, enableAnalyzeLN = false, parsed = null) {
    const needsConvert = Boolean(cvtFlag) && (String(cvtFlag).includes("IN") || String(cvtFlag).includes("HO"));
    const pObj = parsed ? needsConvert ? cloneOsuParser(parsed) : parsed : (() => {
      const p2 = new OsuFileParser(osuText);
      p2.process();
      return p2;
    })();
    let p = pObj.getParsedData();
    let lnRatio;
    if (cvtFlag) {
      if (String(cvtFlag).includes("IN")) {
        try {
          pObj.modIN();
        } catch {
        }
      }
      if (String(cvtFlag).includes("HO")) {
        try {
          pObj.modHO();
        } catch {
        }
      }
    }
    if (!parsed) {
      pObj.noteTimes = pObj.getNoteTimes();
      pObj.objectIntervals = pObj.getObjectIntervals();
    }
    p = pObj.getParsedData();
    lnRatio = pObj.getLNRatio();
    const columnCount2 = pObj.getColumnCount();
    if (p.status === "Fail") {
      return {
        status: "Fail",
        x: 0,
        K: 0,
        T: 0,
        noteSeq: [],
        noteSeqByColumn: [],
        lnSeq: [],
        tailSeq: [],
        lnSeqByColumn: [],
        lnRatio,
        columnCount: columnCount2,
        typePercentageData: null,
        lnPartsRatio: 0
      };
    }
    if (p.status === "NotMania") {
      return {
        status: "NotMania",
        x: 0,
        K: 0,
        T: 0,
        noteSeq: [],
        noteSeqByColumn: [],
        lnSeq: [],
        tailSeq: [],
        lnSeqByColumn: [],
        lnRatio,
        columnCount: columnCount2,
        typePercentageData: null,
        lnPartsRatio: 0
      };
    }
    if (lnRatio <= 0) {
      return {
        status: "NoLN",
        x: 0,
        K: 0,
        T: 0,
        noteSeq: [],
        noteSeqByColumn: [],
        lnSeq: [],
        tailSeq: [],
        lnSeqByColumn: [],
        lnRatio,
        columnCount: columnCount2,
        typePercentageData: null,
        lnPartsRatio: 0
      };
    }
    let od = 0;
    if (odFlag == null) {
      od = p.od;
    } else if (odFlag === "HR") {
      od = 6.462 + 0.715 * p.od;
    } else if (odFlag === "EZ") {
      od = -20.761 + 2.566 * p.od;
    } else {
      od = Number.parseFloat(odFlag);
    }
    const timeScale = speedRate !== 0 ? 1 / speedRate : 1;
    function calcTypeMixLength(p2) {
      const noteSeq2 = [];
      for (let i = 0; i < p2.columns.length; i += 1) {
        const k = p2.columns[i];
        let h = p2.noteStarts[i];
        let t = (p2.noteTypes[i] & 128) !== 0 ? p2.noteEnds[i] : -1;
        h = Math.floor(h * timeScale);
        t = t >= 0 ? Math.floor(t * timeScale) : t;
        noteSeq2.push([k, h, t]);
      }
      return getCuttedNoteSeq(noteSeq2).length;
    }
    function getTypePercentageData(p2, HB_NoteSeq, osuText2, speedRate2, odFlag2, cvtFlag2, parsed2 = null) {
      const Mix_Length = calcTypeMixLength(p2);
      const HB_Length = HB_NoteSeq.length;
      const LNParts2 = getLNParts(true, osuText2, speedRate2, odFlag2, cvtFlag2, parsed2);
      const LN_NoteSeq = [];
      for (let LNPartsIndex = 0; LNPartsIndex < LNParts2.length; LNPartsIndex++) {
        for (let i = LNParts2[LNPartsIndex][0]; i <= LNParts2[LNPartsIndex][1]; i += 1) {
          const k = p2.columns[i];
          let h = p2.noteStarts[i];
          let t = (p2.noteTypes[i] & 128) !== 0 ? p2.noteEnds[i] : -1;
          h = Math.floor(h * timeScale);
          t = t >= 0 ? Math.floor(t * timeScale) : t;
          LN_NoteSeq.push([k, h, t]);
        }
      }
      const LN_Length = getCuttedNoteSeq(LN_NoteSeq).length;
      return [
        ["All", p2.columns.length],
        ["RC", p2.columns.length - Mix_Length],
        ["Mix", Mix_Length - HB_Length],
        ["HB", HB_Length - LN_Length],
        ["LN", LN_Length]
      ];
    }
    const LNParts = getLNParts(false, osuText, speedRate, odFlag, cvtFlag, parsed);
    const shouldCalcData = enableAnalyzeLN;
    if (LNParts.length <= 0) {
      return {
        status: "NoLN",
        x: 0,
        K: 0,
        T: 0,
        noteSeq: [],
        noteSeqByColumn: [],
        lnSeq: [],
        tailSeq: [],
        lnSeqByColumn: [],
        lnRatio,
        columnCount: columnCount2,
        typePercentageData: shouldCalcData ? getTypePercentageData(p, [], osuText, speedRate, odFlag, cvtFlag, parsed) : null,
        lnPartsRatio: 0
      };
    }
    const noteSeq_Temp = [];
    for (let LNPartsIndex = 0; LNPartsIndex < LNParts.length; LNPartsIndex++) {
      for (let i = LNParts[LNPartsIndex][0]; i <= LNParts[LNPartsIndex][1]; i += 1) {
        const k = p.columns[i];
        let h = p.noteStarts[i];
        let t = (p.noteTypes[i] & 128) !== 0 ? p.noteEnds[i] : -1;
        h = Math.floor(h * timeScale);
        t = t >= 0 ? Math.floor(t * timeScale) : t;
        noteSeq_Temp.push([k, h, t]);
      }
    }
    const noteSeq = getCuttedNoteSeq(noteSeq_Temp);
    const typePercentageData = shouldCalcData ? getTypePercentageData(p, noteSeq, osuText, speedRate, odFlag, cvtFlag, parsed) : null;
    if (noteSeq.length <= 0) {
      return {
        status: "NoLN",
        x: 0,
        K: 0,
        T: 0,
        noteSeq: [],
        noteSeqByColumn: [],
        lnSeq: [],
        tailSeq: [],
        lnSeqByColumn: [],
        lnRatio,
        columnCount: columnCount2,
        typePercentageData,
        lnPartsRatio: 0
      };
    }
    let x = 0.3 * Math.sqrt((64.5 - Math.ceil(od * 3)) / 500);
    x = Math.min(x, 0.6 * (x - 0.09) + 0.09);
    noteSeq.sort((a, b) => {
      if (a[1] !== b[1]) return a[1] - b[1];
      return a[0] - b[0];
    });
    const K = p.columnCount;
    const noteSeqByColumn = Array.from({ length: K }, () => []);
    for (const n of noteSeq) {
      const col = n[0];
      if (col >= 0 && col < K) noteSeqByColumn[col].push(n);
    }
    const lnSeq = noteSeq.filter((n) => n[2] >= 0);
    const tailSeq = [...lnSeq].sort((a, b) => a[2] - b[2]);
    const lnSeqByColumn = Array.from({ length: K }, () => []);
    for (const n of lnSeq) {
      const col = n[0];
      if (col >= 0 && col < K) lnSeqByColumn[col].push(n);
    }
    const maxHead = noteSeq.length ? Math.max(...noteSeq.map((n) => n[1])) : 0;
    const maxTail = noteSeq.length ? Math.max(...noteSeq.map((n) => n[2])) : 0;
    const T = Math.max(maxHead, maxTail) + 1;
    return {
      status: "OK",
      x,
      K,
      T,
      noteSeq,
      noteSeqByColumn,
      lnSeq,
      tailSeq,
      lnSeqByColumn,
      lnRatio,
      columnCount: columnCount2,
      typePercentageData,
      lnPartsRatio: noteSeq.length / p.columns.length
    };
  }
  function getKeyUsage4003(K, T, noteSeq, baseCorners) {
    const keyUsage400 = {};
    for (let k = 0; k < K; k += 1) {
      keyUsage400[k] = new Array(baseCorners.length).fill(0);
    }
    for (const [k, h, t] of noteSeq) {
      const startTime = Math.max(h, 0);
      const endTime = t < 0 ? h : Math.min(t, T - 1);
      const left400Idx = bisectLeft(baseCorners, startTime - 400);
      const leftIdx = bisectLeft(baseCorners, startTime);
      const rightIdx = bisectLeft(baseCorners, endTime);
      const right400Idx = bisectLeft(baseCorners, endTime + 400);
      for (let idx = leftIdx; idx < rightIdx; idx += 1) {
        keyUsage400[k][idx] += 3.75 + Math.min(endTime - startTime, 1500) / 150;
      }
      for (let idx = left400Idx; idx < leftIdx; idx += 1) {
        keyUsage400[k][idx] += 3.75 - 3.75 / 400 ** 2 * (baseCorners[idx] - startTime) ** 2;
      }
      for (let idx = rightIdx; idx < right400Idx; idx += 1) {
        keyUsage400[k][idx] += 3.75 - 3.75 / 400 ** 2 * Math.abs(baseCorners[idx] - endTime) ** 2;
      }
    }
    return keyUsage400;
  }
  function computeJbar3(K, x, noteSeqByColumn, baseCorners) {
    const jackNerfer3 = (delta) => 1 - 7e-5 * (0.15 + Math.abs(delta - 0.08)) ** -4;
    const Jks = {};
    const deltaKs = {};
    for (let k = 0; k < K; k += 1) {
      Jks[k] = new Array(baseCorners.length).fill(0);
      deltaKs[k] = new Array(baseCorners.length).fill(1e9);
    }
    for (let k = 0; k < K; k += 1) {
      const notes = noteSeqByColumn[k] || [];
      for (let i = 0; i < notes.length - 1; i += 1) {
        const start = notes[i][1];
        const end = notes[i + 1][1];
        const leftIdx = bisectLeft(baseCorners, start);
        const rightIdx = bisectLeft(baseCorners, end);
        if (leftIdx >= rightIdx) continue;
        const delta = 1e-3 * (end - start);
        const val = delta ** -1 * (delta + 0.11 * x ** 0.25) ** -1;
        const jVal = val * jackNerfer3(delta);
        for (let idx = leftIdx; idx < rightIdx; idx += 1) {
          Jks[k][idx] = jVal;
          deltaKs[k][idx] = delta;
        }
      }
    }
    const JbarKs = {};
    for (let k = 0; k < K; k += 1) {
      JbarKs[k] = smoothOnCorners(baseCorners, Jks[k], 500, 1e-3, "sum");
    }
    const Jbar = new Array(baseCorners.length).fill(0);
    for (let i = 0; i < baseCorners.length; i += 1) {
      let num = 0;
      let den = 0;
      for (let k = 0; k < K; k += 1) {
        const v = JbarKs[k][i];
        const w = 1 / deltaKs[k][i];
        num += Math.max(v, 0) ** 5 * w;
        den += w;
      }
      const raw = num / Math.max(1e-9, den);
      Jbar[i] = raw ** (1 / 5);
    }
    return { deltaKs, Jbar };
  }
  function computePbar3(x, noteSeq, lnRep, anchor, baseCorners) {
    const streamBooster = (delta) => {
      const expr = 7.5 / delta;
      if (160 < expr && expr < 360) {
        return 1 + 17e-8 * (expr - 160) * (expr - 360) ** 2;
      }
      return 1;
    };
    const pStep = new Array(baseCorners.length).fill(0);
    for (let i = 0; i < noteSeq.length - 1; i += 1) {
      const hL = noteSeq[i][1];
      const hR = noteSeq[i + 1][1];
      const deltaTime = hR - hL;
      if (deltaTime < 1e-9) {
        const spike = 1e3 * (0.02 * (4 / x - 24)) ** 0.25;
        const leftIdx2 = bisectLeft(baseCorners, hL);
        const rightIdx2 = bisectRight2(baseCorners, hL);
        for (let idx = leftIdx2; idx < rightIdx2; idx += 1) {
          pStep[idx] += spike;
        }
        continue;
      }
      const leftIdx = bisectLeft(baseCorners, hL);
      const rightIdx = bisectLeft(baseCorners, hR);
      if (leftIdx >= rightIdx) continue;
      const delta = 1e-3 * deltaTime;
      const v = 1 + 6 * 1e-3 * lnSum(hL, hR, lnRep);
      const bVal = streamBooster(delta);
      let inc = 0;
      if (delta < 2 * x / 3) {
        inc = delta ** -1 * (0.08 * x ** -1 * (1 - 24 * x ** -1 * (delta - x / 2) ** 2)) ** 0.25 * Math.max(bVal, v);
      } else {
        inc = delta ** -1 * (0.08 * x ** -1 * (1 - 24 * x ** -1 * (x / 6) ** 2)) ** 0.25 * Math.max(bVal, v);
      }
      for (let idx = leftIdx; idx < rightIdx; idx += 1) {
        pStep[idx] += Math.min(inc * anchor[idx], Math.max(inc, inc * 2 - 10));
      }
    }
    return smoothOnCorners(baseCorners, pStep, 500, 1e-3, "sum");
  }
  function computeCAndKs3(K, noteSeq, keyUsage, baseCorners) {
    const noteHitTimes = noteSeq.map((n) => n[1]).sort((a, b) => a - b);
    const CStep = new Float64Array(baseCorners.length);
    let lo = 0;
    let hi = 0;
    for (let i = 0; i < baseCorners.length; i += 1) {
      const s = baseCorners[i];
      const low = s - 500;
      const high = s + 500;
      while (lo < noteHitTimes.length && noteHitTimes[lo] < low) {
        lo += 1;
      }
      while (hi < noteHitTimes.length && noteHitTimes[hi] < high) {
        hi += 1;
      }
      CStep[i] = hi - lo;
    }
    const KsStep = new Float64Array(baseCorners.length);
    for (let i = 0; i < baseCorners.length; i += 1) {
      let count = 0;
      for (let k = 0; k < K; k += 1) {
        if (keyUsage[k][i]) count += 1;
      }
      KsStep[i] = Math.max(count, 1);
    }
    return { CStep, KsStep };
  }
  var MIN_LN_PERCENTAGE = 20;
  var MIN_LN_DENSITY = MIN_LN_PERCENTAGE * 0.01;
  var TYPELN_MIN_LN_DENSITY = 100 * 0.01;
  function parseTimingsAndDetectSV(osuText) {
    const lines = osuText.split("\n");
    let inTiming = false;
    const uninherited = [];
    let svTotalMs = 0;
    let svIntervals = 0;
    let inSV = false;
    let svStartTime = 0;
    const SV_EPS = 0.05;
    for (const line of lines) {
      const t = line.trim();
      if (t === "[TimingPoints]") {
        inTiming = true;
        continue;
      }
      if (inTiming && t.startsWith("[")) break;
      if (!inTiming || t.startsWith("//") || t === "") continue;
      const parts = t.split(",");
      const offset = parseFloat(parts[0]);
      const beatLength = parseFloat(parts[1]);
      const signature = parseInt(parts[2]) || 4;
      if (beatLength > 0) {
        uninherited.push({ offset, beatLength, signature });
      } else {
        const vel = -100 / beatLength;
        const isNonOne = Math.abs(vel - 1) > SV_EPS;
        if (isNonOne && !inSV) {
          svIntervals++;
          inSV = true;
          svStartTime = offset;
        } else if (!isNonOne && inSV) {
          svTotalMs += offset - svStartTime;
          inSV = false;
        }
      }
    }
    if (inSV) svTotalMs += (uninherited.length > 0 ? uninherited[uninherited.length - 1].offset : 0) - svStartTime;
    const timings = uninherited.length > 0 ? uninherited : [{ offset: 0, beatLength: 500, signature: 4 }];
    const isSV = svIntervals > 1 && svTotalMs > 2e3;
    return { timings, isSV };
  }
  function getUnitLength(timings, timeMs) {
    let active = timings[0];
    for (const tp of timings) {
      if (tp.offset <= timeMs) active = tp;
      else break;
    }
    return active.signature * active.beatLength * 4;
  }
  function computeLNDuration(p, timeStart, timeEnd, noteStartIdx, noteEndIdx) {
    let merged = 0;
    let curStart = -1e300, curEnd = -1e300;
    for (let k = noteStartIdx; k <= noteEndIdx; k++) {
      if (p.noteStarts[k] >= timeEnd) break;
      if ((p.noteTypes[k] & 128) !== 0) {
        if (curStart !== -1e300 && p.noteStarts[k] > curEnd) {
          merged += curEnd - curStart;
          curStart = -1e300;
          curEnd = -1e300;
        }
        if (curStart === -1e300) {
          curStart = p.noteStarts[k];
          curEnd = p.noteEnds[k];
        } else {
          curEnd = Math.max(curEnd, p.noteEnds[k]);
        }
      }
    }
    if (curStart !== -1e300) merged += curEnd - curStart;
    return merged;
  }
  function getLNParts(pureLN, osuText, _speedRate, odFlag, cvtFlag, parsed = null) {
    const MinLNDensity = pureLN ? TYPELN_MIN_LN_DENSITY : MIN_LN_DENSITY;
    const needsConvert = Boolean(cvtFlag) && (String(cvtFlag).includes("IN") || String(cvtFlag).includes("HO"));
    const pObj = parsed ? needsConvert ? cloneOsuParser(parsed) : parsed : (() => {
      const p2 = new OsuFileParser(osuText);
      p2.process();
      return p2;
    })();
    let p = pObj.getParsedData();
    let lnRatio;
    if (cvtFlag) {
      if (String(cvtFlag).includes("IN")) {
        try {
          pObj.modIN();
        } catch {
        }
      }
      if (String(cvtFlag).includes("HO")) {
        try {
          pObj.modHO();
        } catch {
        }
      }
    }
    if (!parsed) {
      pObj.noteTimes = pObj.getNoteTimes();
      pObj.objectIntervals = pObj.getObjectIntervals();
    }
    p = pObj.getParsedData();
    lnRatio = pObj.getLNRatio();
    const columnCount2 = pObj.getColumnCount();
    if (p.status === "Fail" || p.status === "NotMania" || lnRatio <= 0) return new Array();
    const speedRate = _speedRate !== 0 ? _speedRate : 1;
    const { timings: tpTimings, isSV } = parseTimingsAndDetectSV(osuText);
    const SV_FIXED_BLOCK = 5e3;
    function getBlockLength(timeMs) {
      if (isSV) return SV_FIXED_BLOCK * speedRate;
      return getUnitLength(tpTimings, timeMs) * speedRate;
    }
    function isLNPercentageValid(riceCount, LNCount, MinLnDensity) {
      if (riceCount + LNCount === 0) return false;
      return LNCount / (riceCount + LNCount) >= MinLnDensity;
    }
    function isLNDurationValid(noteStartIdx, noteEndIdx, blockStart2, blockEnd, threshold) {
      if (noteStartIdx === -1) return false;
      const duration = computeLNDuration(p, blockStart2, blockEnd, noteStartIdx, noteEndIdx);
      return duration / (blockEnd - blockStart2) > threshold;
    }
    function countNotesInRange(timeStart, timeEnd, startIndex) {
      let rc = 0, ln = 0;
      let noteStartIdx = -1, noteEndIdx = -1;
      let idx = startIndex;
      while (idx < p.columns.length && p.noteStarts[idx] < timeEnd) {
        if (p.noteStarts[idx] >= timeStart) {
          if ((p.noteTypes[idx] & 128) === 0) rc++;
          else ln++;
          if (noteStartIdx === -1) noteStartIdx = idx;
          noteEndIdx = idx;
        }
        idx++;
      }
      return { riceCount: rc, lnCount: ln, noteStartIdx, noteEndIdx, nextIndex: idx };
    }
    const firstNoteTime = p.noteStarts[0];
    const lastNoteTime = p.noteStarts[p.columns.length - 1];
    let blockStart = firstNoteTime;
    let WindowList1 = new Array();
    let scanIndex = 0;
    while (blockStart <= lastNoteTime) {
      const blockLen = getBlockLength(blockStart);
      const blockEnd = blockStart + blockLen;
      const block = countNotesInRange(blockStart, blockEnd, scanIndex);
      scanIndex = block.nextIndex;
      if (block.noteStartIdx === -1) {
        blockStart = blockEnd;
        continue;
      }
      if (isLNPercentageValid(block.riceCount, block.lnCount, MinLNDensity)) {
        let extendEnd = blockEnd;
        let extendNoteEnd = block.noteEndIdx;
        let accumRC = block.riceCount;
        let accumLN = block.lnCount;
        while (true) {
          const nextStart = extendEnd;
          const nextEnd = nextStart + getBlockLength(nextStart);
          const peek = countNotesInRange(nextStart, nextEnd, scanIndex);
          if (peek.noteStartIdx === -1) break;
          if (!isLNDurationValid(peek.noteStartIdx, peek.noteEndIdx, nextStart, nextEnd, 0.25)) break;
          if (!isLNPercentageValid(accumRC + peek.riceCount, accumLN + peek.lnCount, MinLNDensity)) break;
          extendEnd = nextEnd;
          extendNoteEnd = peek.noteEndIdx;
          accumRC += peek.riceCount;
          accumLN += peek.lnCount;
          scanIndex = peek.nextIndex;
        }
        WindowList1.push([block.noteStartIdx, extendNoteEnd]);
        blockStart = extendEnd;
      } else {
        const nextStart = blockEnd;
        const nextEnd = nextStart + getBlockLength(nextStart);
        const peek = countNotesInRange(nextStart, nextEnd, scanIndex);
        if (peek.noteStartIdx !== -1 && !pureLN && isLNDurationValid(peek.noteStartIdx, peek.noteEndIdx, nextStart, nextEnd, 0.25)) {
          WindowList1.push([block.noteStartIdx, peek.noteEndIdx]);
          scanIndex = peek.nextIndex;
          blockStart = nextEnd;
        } else {
          scanIndex = peek.nextIndex;
          blockStart = nextEnd;
        }
      }
    }
    if (WindowList1.length === 0) return WindowList1;
    let WindowList2 = new Array();
    let windowStartIndex = -1;
    let windowEndIndex = -1;
    for (let i = 0; i < WindowList1.length; i++) {
      if (windowStartIndex !== -1) {
        if (WindowList1[i][0] <= windowEndIndex + 1) {
          windowEndIndex = WindowList1[i][1];
        } else {
          WindowList2.push([windowStartIndex, windowEndIndex]);
          windowStartIndex = -1;
        }
      }
      if (windowStartIndex === -1) {
        windowStartIndex = WindowList1[i][0];
        windowEndIndex = WindowList1[i][1];
      }
      if (i + 1 >= WindowList1.length && windowStartIndex !== -1) {
        WindowList2.push([windowStartIndex, windowEndIndex]);
      }
    }
    WindowList1 = null;
    return WindowList2;
  }
  function getCuttedNoteSeq(noteSeq_Temp) {
    const LNTimes = [];
    let currentTime = void 0;
    let LNStartTime = -1e300;
    let LNEndTime = -1e300;
    let LNRangeList = new Array();
    for (const [, start, end] of noteSeq_Temp) {
      if (start !== currentTime) {
        if (LNStartTime !== -1e300 && LNEndTime < start) {
          LNRangeList.push([LNStartTime, LNEndTime]);
          LNStartTime = -1e300;
          LNEndTime = -1e300;
        }
        currentTime = start;
      }
      if (end !== -1) {
        if (LNStartTime === -1e300) LNStartTime = start;
        LNEndTime = Math.max(LNEndTime, end);
      }
    }
    if (LNStartTime !== -1e300) LNRangeList.push([LNStartTime, LNEndTime]);
    if (LNRangeList.length <= 0) return [];
    let i = 0;
    const noteSeq = [];
    for (const [k, start, end] of noteSeq_Temp) {
      if (start > LNRangeList[i][1]) i++;
      if (i >= LNRangeList.length) break;
      if (start >= LNRangeList[i][0]) noteSeq.push([k, start, end]);
    }
    return noteSeq;
  }
  function calculateLN(osuText, speedRate = 1, odFlag = null, cvtFlag = null, options = {}, parsed = null) {
    const withGraph = options?.withGraph === true;
    const enableAnalyzeLN = options?.enableAnalyzeLN === true;
    const {
      status,
      x,
      K,
      T,
      noteSeq,
      noteSeqByColumn,
      lnSeq,
      tailSeq,
      lnRatio,
      columnCount: columnCount2,
      typePercentageData,
      lnPartsRatio
    } = preprocessFile2(osuText, speedRate, odFlag, cvtFlag, enableAnalyzeLN, parsed);
    if (status === "Fail") return -1;
    if (status === "NotMania") return -2;
    if (status === "NoLN") return { NoLN: true, typePercentageData };
    if (!noteSeq.length || K <= 0) return -1;
    const { allCorners, baseCorners, ACorners } = getCorners(T, noteSeq);
    const keyUsage = getKeyUsage(K, T, noteSeq, baseCorners);
    const activeColumns = baseCorners.map((_, i) => {
      const active = [];
      for (let k = 0; k < K; k += 1) {
        if (keyUsage[k][i]) active.push(k);
      }
      return active;
    });
    const keyUsage400 = getKeyUsage4003(K, T, noteSeq, baseCorners);
    const anchor = computeAnchor(K, keyUsage400, baseCorners);
    const { deltaKs, Jbar: JbarBase } = computeJbar3(K, x, noteSeqByColumn, baseCorners);
    const Jbar = interpValues(allCorners, baseCorners, JbarBase);
    const XbarBase = computeXbar(K, x, noteSeqByColumn, activeColumns, baseCorners);
    const Xbar = interpValues(allCorners, baseCorners, XbarBase);
    const lnRep = lnBodiesCountSparseRepresentation(lnSeq, T);
    const PbarBase = computePbar3(x, noteSeq, lnRep, anchor, baseCorners);
    const Pbar = interpValues(allCorners, baseCorners, PbarBase);
    const AbarBase = computeAbar(K, activeColumns, deltaKs, ACorners, baseCorners);
    const Abar = interpValues(allCorners, ACorners, AbarBase);
    const RbarBase = computeRbar(K, x, noteSeqByColumn, tailSeq, baseCorners);
    const Rbar = interpValues(allCorners, baseCorners, RbarBase);
    const { CStep, KsStep } = computeCAndKs3(K, noteSeq, keyUsage, baseCorners);
    const CArr = stepInterp3(allCorners, baseCorners, CStep);
    const KsArr = stepInterp3(allCorners, baseCorners, KsStep);
    const DAll = new Array(allCorners.length).fill(0);
    for (let i = 0; i < allCorners.length; i += 1) {
      const leftPart = 0.4 * (Abar[i] ** (3 / KsArr[i]) * Math.min(Jbar[i], 8 + 0.85 * Jbar[i])) ** 1.5;
      const rightPart = 0.6 * (Abar[i] ** (2 / 3) * (0.8 * Pbar[i] + Rbar[i] * 35 / (CArr[i] + 8))) ** 1.5;
      const SAll = (leftPart + rightPart) ** (2 / 3);
      const TAll = Abar[i] ** (3 / KsArr[i]) * Xbar[i] / (Xbar[i] + SAll + 1);
      DAll[i] = 2.7 * SAll ** 0.5 * TAll ** 1.5 + SAll * 0.27;
    }
    const gaps = new Array(allCorners.length).fill(0);
    gaps[0] = (allCorners[1] - allCorners[0]) / 2;
    gaps[gaps.length - 1] = (allCorners[allCorners.length - 1] - allCorners[allCorners.length - 2]) / 2;
    for (let i = 1; i < allCorners.length - 1; i += 1) {
      gaps[i] = (allCorners[i + 1] - allCorners[i - 1]) / 2;
    }
    const effectiveWeights = CArr.map((c, i) => c * gaps[i]);
    const sortedIndices = DAll.map((_, i) => i).sort((a, b) => DAll[a] - DAll[b]);
    const DSorted = sortedIndices.map((i) => DAll[i]);
    const wSorted = sortedIndices.map((i) => effectiveWeights[i]);
    const cumWeights = new Array(wSorted.length).fill(0);
    let running = 0;
    for (let i = 0; i < wSorted.length; i += 1) {
      running += wSorted[i];
      cumWeights[i] = running;
    }
    const totalWeight = cumWeights[cumWeights.length - 1];
    const normCumWeights = cumWeights.map((w) => w / totalWeight);
    const targetPercentiles3 = [0.945, 0.935, 0.925, 0.915, 0.845, 0.835, 0.825, 0.815];
    const percentileIndices = targetPercentiles3.map((p) => bisectLeft(normCumWeights, p));
    const firstGroup = percentileIndices.slice(0, 4).map((idx) => DSorted[Math.min(idx, DSorted.length - 1)]);
    const secondGroup = percentileIndices.slice(4, 8).map((idx) => DSorted[Math.min(idx, DSorted.length - 1)]);
    const percentile93 = firstGroup.reduce((acc, v) => acc + v, 0) / firstGroup.length;
    const percentile83 = secondGroup.reduce((acc, v) => acc + v, 0) / secondGroup.length;
    let num = 0;
    let den = 0;
    for (let i = 0; i < DSorted.length; i += 1) {
      num += DSorted[i] ** 5 * wSorted[i];
      den += wSorted[i];
    }
    const weightedMean = (num / den) ** (1 / 5);
    let sr = 0.88 * percentile93 * 0.25 + 0.94 * percentile83 * 0.2 + weightedMean * 0.55;
    sr = sr ** 1 / 8 ** 1 * 8;
    let lnLengthTerm = 0;
    for (const [, h, t] of lnSeq) {
      lnLengthTerm += Math.min(t - h, 1e3) / 200;
    }
    const totalNotes = noteSeq.length + 0.5 * lnLengthTerm;
    sr *= totalNotes / (totalNotes + 60);
    sr = rescaleHigh(sr);
    sr *= 0.975;
    const ret = {
      star: sr,
      lnRatio,
      columnCount: columnCount2,
      typePercentageData,
      lnPartsRatio
    };
    if (withGraph) {
      const DPre = applyProximityEnvelope(allCorners, DAll, noteSeq);
      const DGraph = smoothDForGraph(allCorners, DPre, noteSeq);
      ret.graph = {
        times: Array.from(allCorners),
        values: DGraph
      };
    }
    return ret;
  }

  // build/mma/ManiaMapAnalyser by Leo_Black/js/estimator/sunnyWindowEstimator.js
  function normalizeSunnyWindowResult(result) {
    if (result?.NoLN) return { star: 0, typePercentageData: result.typePercentageData };
    const ret = normalizeReworkResult(result);
    ret.typePercentageData = result.typePercentageData;
    ret.lnPartsRatio = result.lnPartsRatio;
    return ret;
  }
  function runSunnyWindowEstimatorFromText(osuText, options = {}, parsed = null) {
    const speedRate = options.speedRate ?? 1;
    const odFlag = options.odFlag ?? null;
    const cvtFlag = options.cvtFlag ?? null;
    const withGraph = options.withGraph === true;
    const precomputedSunnyResult = options.classicMod === true ? null : options.precomputedSunnyResult && typeof options.precomputedSunnyResult === "object" ? options.precomputedSunnyResult : null;
    const canReuseSunny = precomputedSunnyResult != null && (!withGraph || precomputedSunnyResult.graph != null);
    const parsedResult = canReuseSunny ? normalizeReworkResult({
      star: precomputedSunnyResult.star,
      lnRatio: precomputedSunnyResult.lnRatio,
      columnCount: precomputedSunnyResult.columnCount,
      graph: withGraph ? precomputedSunnyResult.graph : null
    }) : normalizeReworkResult(calculate(osuText, speedRate, odFlag, cvtFlag, { withGraph }, parsed));
    const rawResultLN = calculateLN(osuText, speedRate, odFlag, cvtFlag, { withGraph, enableAnalyzeLN: options.enableAnalyzeLN === true }, parsed);
    const parsedLN = normalizeSunnyWindowResult(rawResultLN);
    const shouldShowLN = options.enableAlwaysShowLNDifficulty === true || parsedResult.lnRatio > 0.15 || parsedLN.star > 1.5 && parsedLN.star > parsedResult.star * 0.7 || parsedResult.lnPartsRatio > 0.3;
    const LNStar = shouldShowLN && parsedLN.star ? parsedLN.star : 0;
    return {
      ...parsedResult,
      estDiff: estDiff2(parsedResult.star, LNStar, parsedResult.columnCount, options.extendedEstimationRange === true),
      numericDifficulty: null,
      numericDifficultyHint: null,
      typePercentageData: parsedLN.typePercentageData,
      lnStar: LNStar
    };
  }

  // build/mma/ManiaMapAnalyser by Leo_Black/js/estimator/companellaEstimator.js
  var DAN_LABELS = [
    "1",
    "2",
    "3",
    "4",
    "5",
    "6",
    "7",
    "8",
    "9",
    "10",
    "alpha",
    "beta",
    "gamma",
    "delta",
    "epsilon",
    "Emik Zeta",
    "Thaumiel Eta",
    "CloverWisp Theta",
    "iota",
    "kappa"
  ];
  var MIN_DAN = 1;
  var MAX_DAN = 20;
  var VARIANT_TEXT = {
    "--": "low",
    "-": "mid/low",
    "": "mid",
    "+": "mid/high",
    "++": "high"
  };
  function clamp5(value, min, max) {
    return Math.max(min, Math.min(max, value));
  }
  function parsePrediction(rawValue) {
    if (rawValue < MIN_DAN) {
      return { danIndex: 0, variant: "--" };
    }
    if (rawValue >= MAX_DAN) {
      return { danIndex: 19, variant: "++" };
    }
    const danLevel = clamp5(Math.round(rawValue), 1, 20);
    const danIndex = danLevel - 1;
    const offset = rawValue - danLevel;
    let variant;
    if (offset <= -0.3) {
      variant = "--";
    } else if (offset <= -0.1) {
      variant = "-";
    } else if (offset < 0.1) {
      variant = "";
    } else if (offset < 0.3) {
      variant = "+";
    } else {
      variant = "++";
    }
    return {
      danIndex,
      variant
    };
  }
  function capitalizeLabel(label) {
    const text = String(label || "?").trim();
    if (!text) {
      return "?";
    }
    if (/^\d+$/.test(text)) {
      return text;
    }
    return text.split(/\s+/).filter(Boolean).map((part) => part.charAt(0).toUpperCase() + part.slice(1).toLowerCase()).join(" ");
  }
  function buildDisplayDifficulty(label, variant) {
    const variantText = VARIANT_TEXT[variant] || VARIANT_TEXT[""];
    const cappedLabel = capitalizeLabel(label);
    if (/^\d+$/.test(cappedLabel)) {
      return `Reform ${cappedLabel} ${variantText}`;
    }
    return `${cappedLabel} ${variantText}`;
  }

  // engine/livedan/js/lib/parser/noteColumn.js
  function xToColumn2(x, keys) {
    let col = Math.trunc(x / 512 * keys);
    if (col < 0) col = 0;
    if (col > keys - 1) col = keys - 1;
    return col;
  }

  // engine/livedan/js/lib/parser/osuFileParser.js
  function stringToInt2(value) {
    return Math.trunc(Number.parseFloat(value));
  }
  function bisectRight3(arr, target) {
    let lo = 0;
    let hi = arr.length;
    while (lo < hi) {
      const mid = lo + hi >> 1;
      if (arr[mid] <= target) {
        lo = mid + 1;
      } else {
        hi = mid;
      }
    }
    return lo;
  }
  var OsuFileParser2 = class {
    constructor(osuText) {
      this.osuText = osuText;
      this.od = -1;
      this.columnCount = -1;
      this.columns = [];
      this.noteStarts = [];
      this.noteEnds = [];
      this.noteTypes = [];
      this.gameMode = null;
      this.status = "init";
      this.lnRatio = 0;
      this.noteTimes = {};
      this.metaData = {};
      this.breaks = [];
      this.objectIntervals = [];
      this.timingPoints = [];
    }
    getParsedData() {
      return {
        columnCount: this.columnCount,
        columns: this.columns,
        noteStarts: this.noteStarts,
        noteEnds: this.noteEnds,
        noteTypes: this.noteTypes,
        od: this.od,
        gameMode: this.gameMode,
        status: this.status,
        lnRatio: this.lnRatio,
        metaData: this.metaData,
        breaks: this.breaks,
        objectIntervals: this.objectIntervals
      };
    }
    process() {
      const lines = this.osuText.split(/\r?\n/);
      let inMetadataSection = false;
      let inEventsSection = false;
      let inTimingSection = false;
      for (let i = 0; i < lines.length; i += 1) {
        const line = lines[i].trim();
        if (!line) {
          continue;
        }
        if (line === "[Metadata]") {
          inMetadataSection = true;
          inEventsSection = false;
          inTimingSection = false;
          continue;
        }
        if (line === "[Events]") {
          inMetadataSection = false;
          inEventsSection = true;
          inTimingSection = false;
          continue;
        }
        if (line === "[TimingPoints]") {
          inMetadataSection = false;
          inEventsSection = false;
          inTimingSection = true;
          continue;
        }
        if (line.startsWith("[") && line.endsWith("]")) {
          inMetadataSection = false;
          inEventsSection = false;
          inTimingSection = false;
        }
        if (inMetadataSection && line.includes(":")) {
          const splitIdx = line.indexOf(":");
          const key = line.slice(0, splitIdx).trim();
          const value = line.slice(splitIdx + 1).trim();
          this.metaData[key] = value;
        }
        if (inEventsSection) {
          this.parseEventLine(line);
        }
        if (inTimingSection) {
          this.parseTimingPointLine(line);
        }
        if (line.includes("OverallDifficulty:")) {
          const odPart = line.split(":")[1];
          if (odPart != null) {
            const parsed = Number.parseFloat(odPart.trim());
            if (!Number.isNaN(parsed)) this.od = parsed;
          }
        }
        if (line.includes("CircleSize:")) {
          const csPart = line.split(":")[1];
          if (csPart != null) {
            const cs = csPart.trim();
            this.columnCount = cs === "0" ? 10 : stringToInt2(cs);
          }
        }
        if (line.includes("Mode:")) {
          const modePart = line.split(":")[1];
          if (modePart != null) {
            const mode = modePart.trim();
            this.gameMode = mode;
            if (mode !== "3") {
              this.status = "NotMania";
            }
          }
        }
        if (line === "[HitObjects]") {
          for (let j = i + 1; j < lines.length; j += 1) {
            const objLine = lines[j].trim();
            if (!objLine) continue;
            this.parseHitObject(objLine);
          }
          break;
        }
      }
      this.lnRatio = this.getLNRatio();
      this.noteTimes = this.getNoteTimes();
      this.objectIntervals = this.getObjectIntervals();
      if (!this.timingPoints.length) {
        this.timingPoints = [[0, 500]];
      }
      this.timingPoints.sort((a, b) => a[0] - b[0]);
      if (this.status !== "Fail" && this.status !== "NotMania") {
        this.status = "OK";
      }
    }
    parseEventLine(eventLine) {
      if (!eventLine || eventLine.startsWith("//")) return;
      const params = eventLine.split(",").map((part) => part.trim());
      if (params.length < 3) return;
      if (params[0] !== "2" && params[0] !== "Break") return;
      const breakStart = Number.parseInt(params[1], 10);
      const breakEnd = Number.parseInt(params[2], 10);
      if (Number.isNaN(breakStart) || Number.isNaN(breakEnd)) return;
      if (breakEnd > breakStart) {
        this.breaks.push([breakStart, breakEnd]);
      }
    }
    parseHitObject(objectLine) {
      const params = objectLine.split(",");
      if (params.length < 5) return;
      try {
        const x = stringToInt2(params[0]);
        let column = 0;
        if (this.columnCount > 0) {
          column = xToColumn2(x, this.columnCount);
        }
        this.columns.push(column);
        const noteStart = Number.parseInt(params[2], 10);
        const noteType = Number.parseInt(params[3], 10);
        this.noteStarts.push(noteStart);
        this.noteTypes.push(noteType);
        let noteEnd = noteStart;
        if ((noteType & 128) !== 0 && params.length >= 6) {
          const lastParamChunk = params[5].split(":");
          noteEnd = Number.parseInt(lastParamChunk[0], 10);
        }
        this.noteEnds.push(noteEnd);
      } catch {
        this.status = "Fail";
      }
    }
    parseTimingPointLine(timingLine) {
      if (!timingLine || timingLine.startsWith("//")) return;
      const parts = timingLine.split(",").map((item) => item.trim());
      if (parts.length < 2) return;
      const t = Math.trunc(Number.parseFloat(parts[0]));
      const beatLength = Number.parseFloat(parts[1]);
      const uninherited = parts.length > 6 && parts[6] ? Number.parseInt(parts[6], 10) : 1;
      if (!Number.isNaN(t) && !Number.isNaN(beatLength) && uninherited === 1 && beatLength > 0) {
        this.timingPoints.push([t, beatLength]);
      }
    }
    getBeatLengthAt(timeMs) {
      if (!this.timingPoints.length) return 500;
      const times = this.timingPoints.map((tp) => tp[0]);
      const idx = bisectRight3(times, Math.trunc(timeMs)) - 1;
      if (idx < 0) return this.timingPoints[0][1];
      return this.timingPoints[idx][1];
    }
    getLNRatio() {
      const totalNotes = this.noteTypes.length;
      if (!totalNotes) return 0;
      let lnCount = 0;
      for (const t of this.noteTypes) {
        if ((t & 128) !== 0) lnCount += 1;
      }
      return lnCount / totalNotes;
    }
    getColumnCount() {
      return this.columnCount;
    }
    getNoteTimes() {
      const noteTimes = {};
      for (let i = 0; i < this.columns.length; i += 1) {
        const col = this.columns[i];
        const time = this.noteStarts[i];
        if (!noteTimes[col]) noteTimes[col] = [];
        noteTimes[col].push(time);
      }
      for (const key of Object.keys(noteTimes)) {
        noteTimes[key].sort((a, b) => a - b);
      }
      return noteTimes;
    }
    getObjectIntervals() {
      if (!this.noteStarts.length) return [];
      const sortedStarts = [...this.noteStarts].sort((a, b) => a - b);
      const intervals = [];
      let prevStart = null;
      for (const startTime of sortedStarts) {
        const interval = prevStart == null ? 0 : startTime - prevStart;
        intervals.push([startTime, interval]);
        prevStart = startTime;
      }
      intervals.sort((a, b) => {
        if (b[1] !== a[1]) return b[1] - a[1];
        return a[0] - b[0];
      });
      return intervals;
    }
    modIN() {
      const startsByCol = {};
      for (let i = 0; i < this.columns.length; i += 1) {
        const col = this.columns[i];
        const start = this.noteStarts[i];
        if (!startsByCol[col]) startsByCol[col] = [];
        startsByCol[col].push(Number(start));
      }
      const newObjects = [];
      for (const colText of Object.keys(startsByCol)) {
        const col = Number.parseInt(colText, 10);
        const locations = startsByCol[col];
        locations.sort((a, b) => a - b);
        for (let i = 0; i < locations.length - 1; i += 1) {
          const startTime = locations[i];
          const nextTime = locations[i + 1];
          let duration = nextTime - startTime;
          const beatLength = this.getBeatLengthAt(nextTime);
          duration = Math.max(duration / 2, duration - beatLength / 4);
          const endTime = startTime + duration;
          newObjects.push([
            Math.round(startTime),
            col,
            Math.round(endTime)
          ]);
        }
      }
      newObjects.sort((a, b) => {
        if (a[0] !== b[0]) return a[0] - b[0];
        return a[1] - b[1];
      });
      this.columns = newObjects.map((obj) => obj[1]);
      this.noteStarts = newObjects.map((obj) => obj[0]);
      this.noteTypes = newObjects.map(() => 128);
      this.noteEnds = newObjects.map((obj) => obj[2]);
      this.breaks = [];
      this.lnRatio = this.getLNRatio();
      this.noteTimes = this.getNoteTimes();
      this.objectIntervals = this.getObjectIntervals();
    }
    modHO() {
      for (let i = 0; i < this.noteTypes.length; i += 1) {
        if ((this.noteTypes[i] & 128) !== 0) {
          this.noteTypes[i] = 1;
          this.noteEnds[i] = 0;
        }
      }
      this.lnRatio = this.getLNRatio();
      this.noteTimes = this.getNoteTimes();
      this.objectIntervals = this.getObjectIntervals();
    }
  };

  // engine/livedan/js/lib/rework/reworkMathCore.js
  var BREAK_ZERO_THRESHOLD_MS2 = 400;
  var GRAPH_RESAMPLE_INTERVAL_MS2 = 100;
  var SMOOTH_SIGMA_MS2 = 800;
  function bisectLeft2(arr, target) {
    let lo = 0;
    let hi = arr.length;
    while (lo < hi) {
      const mid = lo + hi >> 1;
      if (arr[mid] < target) lo = mid + 1;
      else hi = mid;
    }
    return lo;
  }
  function bisectRight4(arr, target) {
    let lo = 0;
    let hi = arr.length;
    while (lo < hi) {
      const mid = lo + hi >> 1;
      if (arr[mid] <= target) lo = mid + 1;
      else hi = mid;
    }
    return lo;
  }
  function cumulativeSum2(x, f) {
    const F = new Float64Array(x.length);
    for (let i = 1; i < x.length; i += 1) {
      F[i] = F[i - 1] + f[i - 1] * (x[i] - x[i - 1]);
    }
    return F;
  }
  function queryCumsum2(q, x, F, f) {
    if (q <= x[0]) return 0;
    if (q >= x[x.length - 1]) return F[F.length - 1];
    const i = bisectRight4(x, q) - 1;
    return F[i] + f[i] * (q - x[i]);
  }
  function smoothOnCorners2(x, f, window, scale = 1, mode = "sum") {
    const F = cumulativeSum2(x, f);
    const g = new Float64Array(f.length);
    for (let i = 0; i < x.length; i += 1) {
      const s = x[i];
      const a = Math.max(s - window, x[0]);
      const b = Math.min(s + window, x[x.length - 1]);
      const val = queryCumsum2(b, x, F, f) - queryCumsum2(a, x, F, f);
      if (mode === "avg") {
        g[i] = b - a > 0 ? val / (b - a) : 0;
      } else {
        g[i] = scale * val;
      }
    }
    return g;
  }
  function interpValues2(newX, oldX, oldVals) {
    const out = new Float64Array(newX.length);
    let idx = 0;
    for (let i = 0; i < newX.length; i += 1) {
      const x = newX[i];
      if (x <= oldX[0]) {
        out[i] = oldVals[0];
        continue;
      }
      if (x >= oldX[oldX.length - 1]) {
        out[i] = oldVals[oldVals.length - 1];
        continue;
      }
      while (idx + 1 < oldX.length && oldX[idx + 1] < x) {
        idx += 1;
      }
      const x0 = oldX[idx];
      const x1 = oldX[idx + 1];
      const y0 = oldVals[idx];
      const y1 = oldVals[idx + 1];
      if (x1 === x0) {
        out[i] = y0;
        continue;
      }
      const t = (x - x0) / (x1 - x0);
      out[i] = y0 + t * (y1 - y0);
    }
    return out;
  }
  function gaussianFilter1d2(data, sigmaSamples) {
    if (!Number.isFinite(sigmaSamples) || sigmaSamples <= 0) {
      return Array.from(data);
    }
    const radius = Math.max(1, Math.trunc(4 * sigmaSamples + 0.5));
    const kernelSize = radius * 2 + 1;
    const kernel = new Float64Array(kernelSize);
    let kernelSum = 0;
    for (let i = -radius; i <= radius; i += 1) {
      const v = Math.exp(-0.5 * (i / sigmaSamples) ** 2);
      kernel[i + radius] = v;
      kernelSum += v;
    }
    for (let i = 0; i < kernelSize; i += 1) {
      kernel[i] /= kernelSum;
    }
    const padded = new Float64Array(data.length + radius * 2);
    for (let i = 0; i < data.length; i += 1) {
      padded[i + radius] = data[i];
    }
    const out = new Float64Array(data.length);
    for (let i = 0; i < data.length; i += 1) {
      let acc = 0;
      for (let k = 0; k < kernelSize; k += 1) {
        acc += padded[i + k] * kernel[k];
      }
      out[i] = acc;
    }
    return Array.from(out);
  }
  function rescaleHigh2(sr) {
    if (sr <= 9) return sr;
    return 9 + (sr - 9) * (1 / 1.2);
  }
  function mergeByHead2(a, b) {
    const result = [];
    let i = 0;
    let j = 0;
    while (i < a.length && j < b.length) {
      if (a[i][1] <= b[j][1]) {
        result.push(a[i]);
        i += 1;
      } else {
        result.push(b[j]);
        j += 1;
      }
    }
    while (i < a.length) {
      result.push(a[i]);
      i += 1;
    }
    while (j < b.length) {
      result.push(b[j]);
      j += 1;
    }
    return result;
  }
  function applyProximityEnvelope2(allCorners, DAll, noteSeq) {
    if (!noteSeq.length) {
      return Array.from(DAll);
    }
    const noteTimes = noteSeq.map((n) => Number(n[1])).filter((v) => Number.isFinite(v)).sort((a, b) => a - b);
    if (!noteTimes.length) {
      return Array.from(DAll);
    }
    const proximityFadeMs = 500;
    const out = new Float64Array(allCorners.length);
    for (let i = 0; i < allCorners.length; i += 1) {
      const t = allCorners[i];
      const idx = bisectLeft2(noteTimes, t);
      const after = idx < noteTimes.length ? Math.abs(noteTimes[idx] - t) : Number.POSITIVE_INFINITY;
      const before = idx > 0 ? Math.abs(noteTimes[idx - 1] - t) : Number.POSITIVE_INFINITY;
      const d = Math.min(after, before);
      const ratio = Math.max(0, Math.min(d / proximityFadeMs, 1));
      const envelope = 0.5 * (1 + Math.cos(Math.PI * ratio));
      out[i] = DAll[i] * envelope;
    }
    return Array.from(out);
  }
  function smoothDForGraph2(allCorners, DAll, noteSeq) {
    if (!allCorners.length || !DAll.length) {
      return [];
    }
    const tStart = allCorners[0];
    const tEnd = allCorners[allCorners.length - 1];
    const uniformTimes = [];
    for (let t = tStart; t <= tEnd + GRAPH_RESAMPLE_INTERVAL_MS2; t += GRAPH_RESAMPLE_INTERVAL_MS2) {
      uniformTimes.push(t);
    }
    const noteTimes = noteSeq.map((n) => Number(n[1])).filter((v) => Number.isFinite(v)).sort((a, b) => a - b);
    const uniformD = interpValues2(uniformTimes, allCorners, DAll);
    if (noteTimes.length) {
      for (let i = 0; i < uniformTimes.length; i += 1) {
        const t = uniformTimes[i];
        const idx = bisectLeft2(noteTimes, t);
        const after = idx < noteTimes.length ? Math.abs(noteTimes[idx] - t) : Number.POSITIVE_INFINITY;
        const before = idx > 0 ? Math.abs(noteTimes[idx - 1] - t) : Number.POSITIVE_INFINITY;
        const dist = Math.min(after, before);
        if (dist > BREAK_ZERO_THRESHOLD_MS2) {
          uniformD[i] = 0;
        }
      }
    }
    const sigmaSamples = SMOOTH_SIGMA_MS2 / GRAPH_RESAMPLE_INTERVAL_MS2;
    const smoothed = gaussianFilter1d2(uniformD, sigmaSamples);
    if (noteTimes.length) {
      for (let i = 0; i < uniformTimes.length; i += 1) {
        const t = uniformTimes[i];
        const idx = bisectLeft2(noteTimes, t);
        const after = idx < noteTimes.length ? Math.abs(noteTimes[idx] - t) : Number.POSITIVE_INFINITY;
        const before = idx > 0 ? Math.abs(noteTimes[idx - 1] - t) : Number.POSITIVE_INFINITY;
        const dist = Math.min(after, before);
        if (dist > BREAK_ZERO_THRESHOLD_MS2) {
          smoothed[i] = 0;
        }
      }
    }
    return Array.from(interpValues2(allCorners, uniformTimes, smoothed));
  }
  var jackNerfer2 = (delta) => 1 - 7e-5 * (0.15 + Math.abs(delta - 0.08)) ** -4;
  var targetPercentiles2 = [0.945, 0.935, 0.925, 0.915, 0.845, 0.835, 0.825, 0.815];

  // engine/livedan/js/lib/rework/sunnyAlgorithm.js
  function stepInterp4(newX, oldX, oldVals) {
    const out = new Float64Array(newX.length);
    let idx = 0;
    for (let i = 0; i < newX.length; i += 1) {
      const x = newX[i];
      while (idx + 1 < oldX.length && oldX[idx + 1] < x) {
        idx += 1;
      }
      const clamped = Math.max(0, Math.min(idx, oldVals.length - 1));
      out[i] = oldVals[clamped];
    }
    return out;
  }
  function findNextNoteInColumn2(note, times, noteSeqByColumn) {
    const k = note[0];
    const h = note[1];
    const idx = bisectLeft2(times, h);
    return idx + 1 < noteSeqByColumn[k].length ? noteSeqByColumn[k][idx + 1] : [0, 1e9, 1e9];
  }
  function cloneOsuParser2(src) {
    const p = new OsuFileParser2("");
    p.od = src.od;
    p.columnCount = src.columnCount;
    p.columns = [...src.columns];
    p.noteStarts = [...src.noteStarts];
    p.noteEnds = [...src.noteEnds];
    p.noteTypes = [...src.noteTypes];
    p.gameMode = src.gameMode;
    p.status = src.status;
    p.lnRatio = src.lnRatio;
    p.metaData = { ...src.metaData };
    p.breaks = src.breaks.map((b) => [...b]);
    p.objectIntervals = src.objectIntervals.map((o) => [...o]);
    p.timingPoints = src.timingPoints.map((tp) => [...tp]);
    return p;
  }
  function preprocessFile3(osuText, speedRate, odFlag, cvtFlag, parsed = null) {
    const needsConvert = Boolean(cvtFlag) && (String(cvtFlag).includes("IN") || String(cvtFlag).includes("HO"));
    const pObj = parsed ? needsConvert ? cloneOsuParser2(parsed) : parsed : (() => {
      const p2 = new OsuFileParser2(osuText);
      p2.process();
      return p2;
    })();
    let p = pObj.getParsedData();
    let lnRatio = p.lnRatio;
    const totalNotes = p.columns.length;
    if (cvtFlag) {
      if (String(cvtFlag).includes("IN")) {
        try {
          pObj.modIN();
          lnRatio = pObj.getLNRatio();
        } catch {
        }
      }
      if (String(cvtFlag).includes("HO")) {
        try {
          pObj.modHO();
          lnRatio = pObj.getLNRatio();
        } catch {
        }
      }
    }
    if (!parsed) {
      pObj.noteTimes = pObj.getNoteTimes();
      pObj.objectIntervals = pObj.getObjectIntervals();
    }
    p = pObj.getParsedData();
    lnRatio = pObj.getLNRatio();
    const columnCount2 = pObj.getColumnCount();
    if (p.status === "Fail") {
      return {
        status: "Fail",
        x: 0,
        K: 0,
        T: 0,
        noteSeq: [],
        noteSeqByColumn: [],
        lnSeq: [],
        tailSeq: [],
        lnSeqByColumn: [],
        lnRatio,
        columnCount: columnCount2
      };
    }
    if (p.status === "NotMania") {
      return {
        status: "NotMania",
        x: 0,
        K: 0,
        T: 0,
        noteSeq: [],
        noteSeqByColumn: [],
        lnSeq: [],
        tailSeq: [],
        lnSeqByColumn: [],
        lnRatio,
        columnCount: columnCount2
      };
    }
    let od = 0;
    if (odFlag == null) {
      od = p.od;
    } else if (odFlag === "HR") {
      od = 6.462 + 0.715 * p.od;
    } else if (odFlag === "EZ") {
      od = -20.761 + 2.566 * p.od;
    } else {
      od = Number.parseFloat(odFlag);
    }
    const timeScale = speedRate !== 0 ? 1 / speedRate : 1;
    const noteSeq = [];
    for (let i = 0; i < p.columns.length; i += 1) {
      const k = p.columns[i];
      let h = p.noteStarts[i];
      let t = (p.noteTypes[i] & 128) !== 0 ? p.noteEnds[i] : -1;
      h = Math.floor(h * timeScale);
      t = t >= 0 ? Math.floor(t * timeScale) : t;
      noteSeq.push([k, h, t]);
    }
    let x = 0.3 * Math.sqrt((64.5 - Math.ceil(od * 3)) / 500);
    x = Math.min(x, 0.6 * (x - 0.09) + 0.09);
    noteSeq.sort((a, b) => {
      if (a[1] !== b[1]) return a[1] - b[1];
      return a[0] - b[0];
    });
    noteSeq.shift();
    const K = p.columnCount;
    const noteSeqByColumn = Array.from({ length: K }, () => []);
    for (const n of noteSeq) {
      const col = n[0];
      if (col >= 0 && col < K) noteSeqByColumn[col].push(n);
    }
    const lnSeq = noteSeq.filter((n) => n[2] >= 0);
    const tailSeq = [...lnSeq].sort((a, b) => a[2] - b[2]);
    const lnSeqByColumn = Array.from({ length: K }, () => []);
    for (const n of lnSeq) {
      const col = n[0];
      if (col >= 0 && col < K) lnSeqByColumn[col].push(n);
    }
    const maxHead = noteSeq.length ? Math.max(...noteSeq.map((n) => n[1])) : 0;
    const maxTail = noteSeq.length ? Math.max(...noteSeq.map((n) => n[2])) : 0;
    const T = Math.max(maxHead, maxTail) + 1;
    return {
      status: "OK",
      x,
      K,
      T,
      noteSeq,
      noteSeqByColumn,
      lnSeq,
      tailSeq,
      lnSeqByColumn,
      lnRatio,
      columnCount: columnCount2,
      totalNotes
    };
  }
  function getCorners3(T, noteSeq) {
    const cornersBase = /* @__PURE__ */ new Set();
    for (const [, h, t] of noteSeq) {
      cornersBase.add(h);
      if (t >= 0) cornersBase.add(t);
    }
    const copyBase = [...cornersBase];
    for (const s of copyBase) {
      cornersBase.add(s + 501);
      cornersBase.add(s - 499);
      cornersBase.add(s + 1);
    }
    cornersBase.add(0);
    cornersBase.add(T);
    const baseCorners = [...cornersBase].filter((s) => s >= 0 && s <= T).sort((a, b) => a - b);
    const cornersA = /* @__PURE__ */ new Set();
    for (const [, h, t] of noteSeq) {
      cornersA.add(h);
      if (t >= 0) cornersA.add(t);
    }
    const copyA = [...cornersA];
    for (const s of copyA) {
      cornersA.add(s + 1e3);
      cornersA.add(s - 1e3);
    }
    cornersA.add(0);
    cornersA.add(T);
    const ACorners = [...cornersA].filter((s) => s >= 0 && s <= T).sort((a, b) => a - b);
    const allCorners = [.../* @__PURE__ */ new Set([...baseCorners, ...ACorners])].sort((a, b) => a - b);
    return { allCorners, baseCorners, ACorners };
  }
  function getKeyUsage3(K, T, noteSeq, baseCorners) {
    const keyUsage = {};
    for (let k = 0; k < K; k += 1) {
      keyUsage[k] = new Array(baseCorners.length).fill(false);
    }
    for (const [k, h, t] of noteSeq) {
      const startTime = Math.max(h - 150, 0);
      const endTime = t < 0 ? h + 150 : Math.min(t + 150, T - 1);
      const leftIdx = bisectLeft2(baseCorners, startTime);
      const rightIdx = bisectLeft2(baseCorners, endTime);
      for (let idx = leftIdx; idx < rightIdx; idx += 1) {
        keyUsage[k][idx] = true;
      }
    }
    return keyUsage;
  }
  function getKeyUsage4004(K, T, noteSeq, baseCorners) {
    const keyUsage400 = {};
    for (let k = 0; k < K; k += 1) {
      keyUsage400[k] = new Array(baseCorners.length).fill(0);
    }
    const cornerCoeff = 3.75 / 400 ** 2;
    for (const [k, h, t] of noteSeq) {
      const startTime = Math.max(h, 0);
      const endTime = t < 0 ? h : Math.min(t, T - 1);
      const left400Idx = bisectLeft2(baseCorners, startTime - 400);
      const leftIdx = bisectLeft2(baseCorners, startTime);
      const rightIdx = bisectLeft2(baseCorners, endTime);
      const right400Idx = bisectLeft2(baseCorners, endTime + 400);
      const rampValue = 3.75 + Math.min(endTime - startTime, 1500) / 150;
      for (let idx = leftIdx; idx < rightIdx; idx += 1) {
        keyUsage400[k][idx] += rampValue;
      }
      for (let idx = left400Idx; idx < leftIdx; idx += 1) {
        keyUsage400[k][idx] += 3.75 - cornerCoeff * (baseCorners[idx] - startTime) ** 2;
      }
      for (let idx = rightIdx; idx < right400Idx; idx += 1) {
        keyUsage400[k][idx] += 3.75 - cornerCoeff * Math.abs(baseCorners[idx] - endTime) ** 2;
      }
    }
    return keyUsage400;
  }
  function computeAnchor3(K, keyUsage400, baseCorners) {
    const anchor = new Array(baseCorners.length).fill(0);
    for (let idx = 0; idx < baseCorners.length; idx += 1) {
      const counts = new Array(K).fill(0).map((_, k) => keyUsage400[k][idx]);
      counts.sort((a, b) => b - a);
      const nonZeroCounts = counts.filter((v) => v !== 0);
      if (nonZeroCounts.length > 1) {
        let walk = 0;
        let maxWalk = 0;
        for (let i = 0; i < nonZeroCounts.length - 1; i += 1) {
          walk += nonZeroCounts[i] * (1 - 4 * (0.5 - nonZeroCounts[i + 1] / nonZeroCounts[i]) ** 2);
          maxWalk += nonZeroCounts[i];
        }
        anchor[idx] = walk / maxWalk;
      } else {
        anchor[idx] = 0;
      }
    }
    for (let i = 0; i < anchor.length; i += 1) {
      anchor[i] = 1 + Math.min(anchor[i] - 0.18, 5 * (anchor[i] - 0.22) ** 3);
    }
    return anchor;
  }
  function lnBodiesCountSparseRepresentation2(lnSeq, T) {
    const diff = /* @__PURE__ */ new Map();
    for (const [, h, t] of lnSeq) {
      const t0 = Math.min(h + 60, t);
      const t1 = Math.min(h + 120, t);
      diff.set(t0, (diff.get(t0) || 0) + 1.3);
      diff.set(t1, (diff.get(t1) || 0) + (-1.3 + 1));
      diff.set(t, (diff.get(t) || 0) - 1);
    }
    const pointsSet = /* @__PURE__ */ new Set([0, T]);
    for (const k of diff.keys()) pointsSet.add(k);
    const points = [...pointsSet].sort((a, b) => a - b);
    const values = [];
    const cumsum = [0];
    let curr = 0;
    for (let i = 0; i < points.length - 1; i += 1) {
      const t = points[i];
      if (diff.has(t)) curr += diff.get(t);
      const v = Math.min(curr, 2.5 + 0.5 * curr);
      values.push(v);
      const segLength = points[i + 1] - points[i];
      cumsum.push(cumsum[cumsum.length - 1] + segLength * v);
    }
    return { points, cumsum, values };
  }
  function lnSum2(a, b, lnRep) {
    const { points, cumsum, values } = lnRep;
    const i = bisectRight4(points, a) - 1;
    const j = bisectRight4(points, b) - 1;
    if (i === j) {
      return (b - a) * values[i];
    }
    let total = 0;
    total += (points[i + 1] - a) * values[i];
    total += cumsum[j] - cumsum[i + 1];
    total += (b - points[j]) * values[j];
    return total;
  }
  function computeJbar4(K, x, noteSeqByColumn, baseCorners) {
    const Jks = {};
    const deltaKs = {};
    for (let k = 0; k < K; k += 1) {
      Jks[k] = new Array(baseCorners.length).fill(0);
      deltaKs[k] = new Array(baseCorners.length).fill(1e9);
    }
    for (let k = 0; k < K; k += 1) {
      const notes = noteSeqByColumn[k] || [];
      for (let i = 0; i < notes.length - 1; i += 1) {
        const start = notes[i][1];
        const end = notes[i + 1][1];
        const leftIdx = bisectLeft2(baseCorners, start);
        const rightIdx = bisectLeft2(baseCorners, end);
        if (leftIdx >= rightIdx) continue;
        const delta = 1e-3 * (end - start);
        const val = delta ** -1 * (delta + 0.11 * x ** 0.25) ** -1;
        const jVal = val * jackNerfer2(delta);
        for (let idx = leftIdx; idx < rightIdx; idx += 1) {
          Jks[k][idx] = jVal;
          deltaKs[k][idx] = delta;
        }
      }
    }
    const JbarKs = {};
    for (let k = 0; k < K; k += 1) {
      JbarKs[k] = smoothOnCorners2(baseCorners, Jks[k], 500, 1e-3, "sum");
    }
    const Jbar = new Array(baseCorners.length).fill(0);
    for (let i = 0; i < baseCorners.length; i += 1) {
      let num = 0;
      let den = 0;
      for (let k = 0; k < K; k += 1) {
        const v = JbarKs[k][i];
        const w = 1 / deltaKs[k][i];
        num += Math.max(v, 0) ** 5 * w;
        den += w;
      }
      const raw = num / Math.max(1e-9, den);
      Jbar[i] = raw ** (1 / 5);
    }
    return { deltaKs, Jbar };
  }
  function computeXbar3(K, x, noteSeqByColumn, activeColumns, baseCorners) {
    const crossMatrix2 = [
      [-1],
      [0.075, 0.075],
      [0.125, 0.05, 0.125],
      [0.125, 0.125, 0.125, 0.125],
      [0.175, 0.25, 0.05, 0.25, 0.175],
      [0.175, 0.25, 0.175, 0.175, 0.25, 0.175],
      [0.225, 0.35, 0.25, 0.05, 0.25, 0.35, 0.225],
      [0.225, 0.35, 0.25, 0.225, 0.225, 0.25, 0.35, 0.225],
      [0.275, 0.45, 0.35, 0.25, 0.05, 0.25, 0.35, 0.45, 0.275],
      [0.275, 0.45, 0.35, 0.25, 0.275, 0.275, 0.25, 0.35, 0.45, 0.275],
      [0.325, 0.55, 0.45, 0.35, 0.25, 0.05, 0.25, 0.35, 0.45, 0.55, 0.325]
    ];
    if (K < 1 || K > 10) {
      return new Array(baseCorners.length).fill(0);
    }
    const Xks = {};
    const fastCross = {};
    for (let k = 0; k <= K; k += 1) {
      Xks[k] = new Array(baseCorners.length).fill(0);
      fastCross[k] = new Array(baseCorners.length).fill(0);
    }
    const crossCoeff = crossMatrix2[K];
    for (let k = 0; k <= K; k += 1) {
      let notesInPair = [];
      if (k === 0) {
        notesInPair = noteSeqByColumn[0] || [];
      } else if (k === K) {
        notesInPair = noteSeqByColumn[K - 1] || [];
      } else {
        notesInPair = mergeByHead2(noteSeqByColumn[k - 1] || [], noteSeqByColumn[k] || []);
      }
      for (let i = 1; i < notesInPair.length; i += 1) {
        const start = notesInPair[i - 1][1];
        const end = notesInPair[i][1];
        const idxStart = bisectLeft2(baseCorners, start);
        const idxEnd = bisectLeft2(baseCorners, end);
        if (idxStart >= idxEnd) continue;
        const delta = 1e-3 * (end - start);
        let val = 0.16 * Math.max(x, delta) ** -2;
        const leftActive = activeColumns[Math.min(idxStart, activeColumns.length - 1)] || [];
        const rightActive = activeColumns[Math.min(idxEnd, activeColumns.length - 1)] || [];
        if (!leftActive.includes(k - 1) && !rightActive.includes(k - 1) || !leftActive.includes(k) && !rightActive.includes(k)) {
          val *= 1 - crossCoeff[k];
        }
        const fast = Math.max(0, 0.4 * Math.max(delta, 0.06, 0.75 * x) ** -2 - 80);
        for (let idx = idxStart; idx < idxEnd; idx += 1) {
          Xks[k][idx] = val;
          fastCross[k][idx] = fast;
        }
      }
    }
    const xBase = new Array(baseCorners.length).fill(0);
    for (let i = 0; i < baseCorners.length; i += 1) {
      let sum1 = 0;
      for (let k = 0; k <= K; k += 1) {
        sum1 += Xks[k][i] * crossCoeff[k];
      }
      let sum2 = 0;
      for (let k = 0; k < K; k += 1) {
        sum2 += Math.sqrt(
          fastCross[k][i] * crossCoeff[k] * fastCross[k + 1][i] * crossCoeff[k + 1]
        );
      }
      xBase[i] = sum1 + sum2;
    }
    return smoothOnCorners2(baseCorners, xBase, 500, 1e-3, "sum");
  }
  function computePbar4(x, noteSeq, lnRep, anchor, baseCorners) {
    const streamBooster = (delta) => {
      const expr = 7.5 / delta;
      if (160 < expr && expr < 360) {
        return 1 + 17e-8 * (expr - 160) * (expr - 360) ** 2;
      }
      return 1;
    };
    const pStep = new Array(baseCorners.length).fill(0);
    for (let i = 0; i < noteSeq.length - 1; i += 1) {
      const hL = noteSeq[i][1];
      const hR = noteSeq[i + 1][1];
      const deltaTime = hR - hL;
      if (deltaTime < 1e-9) {
        const spike = 1e3 * (0.02 * (4 / x - 24)) ** 0.25;
        const leftIdx2 = bisectLeft2(baseCorners, hL);
        const rightIdx2 = bisectRight4(baseCorners, hL);
        for (let idx = leftIdx2; idx < rightIdx2; idx += 1) {
          pStep[idx] += spike;
        }
        continue;
      }
      const leftIdx = bisectLeft2(baseCorners, hL);
      const rightIdx = bisectLeft2(baseCorners, hR);
      if (leftIdx >= rightIdx) continue;
      const delta = 1e-3 * deltaTime;
      const v = 1 + 6 * 1e-3 * lnSum2(hL, hR, lnRep);
      const bVal = streamBooster(delta);
      let inc = 0;
      if (delta < 2 * x / 3) {
        inc = delta ** -1 * (0.08 * x ** -1 * (1 - 24 * x ** -1 * (delta - x / 2) ** 2)) ** 0.25 * Math.max(bVal, v);
      } else {
        inc = delta ** -1 * (0.08 * x ** -1 * (1 - 24 * x ** -1 * (x / 6) ** 2)) ** 0.25 * Math.max(bVal, v);
      }
      const incMax = Math.max(inc, inc * 2 - 10);
      for (let idx = leftIdx; idx < rightIdx; idx += 1) {
        pStep[idx] += Math.min(inc * anchor[idx], incMax);
      }
    }
    return smoothOnCorners2(baseCorners, pStep, 500, 1e-3, "sum");
  }
  function computeAbar3(K, activeColumns, deltaKs, ACorners, baseCorners) {
    const dks = {};
    for (let k = 0; k < K - 1; k += 1) {
      dks[k] = new Array(baseCorners.length).fill(0);
    }
    for (let i = 0; i < baseCorners.length; i += 1) {
      const cols = activeColumns[i] || [];
      for (let j = 0; j < cols.length - 1; j += 1) {
        const k0 = cols[j];
        const k1 = cols[j + 1];
        dks[k0][i] = Math.abs(deltaKs[k0][i] - deltaKs[k1][i]) + 0.4 * Math.max(0, Math.max(deltaKs[k0][i], deltaKs[k1][i]) - 0.11);
      }
    }
    const aStep = new Array(ACorners.length).fill(1);
    for (let i = 0; i < ACorners.length; i += 1) {
      const s = ACorners[i];
      let idx = bisectLeft2(baseCorners, s);
      if (idx >= baseCorners.length) idx = baseCorners.length - 1;
      const cols = activeColumns[idx] || [];
      for (let j = 0; j < cols.length - 1; j += 1) {
        const k0 = cols[j];
        const k1 = cols[j + 1];
        const dVal = dks[k0][idx];
        if (dVal < 0.02) {
          aStep[i] *= Math.min(0.75 + 0.5 * Math.max(deltaKs[k0][idx], deltaKs[k1][idx]), 1);
        } else if (dVal < 0.07) {
          aStep[i] *= Math.min(0.65 + 5 * dVal + 0.5 * Math.max(deltaKs[k0][idx], deltaKs[k1][idx]), 1);
        }
      }
    }
    return smoothOnCorners2(ACorners, aStep, 250, 1, "avg");
  }
  function computeRbar2(K, x, noteSeqByColumn, tailSeq, baseCorners) {
    const RStep = new Array(baseCorners.length).fill(0);
    const timesByColumn = {};
    for (let i = 0; i < K; i += 1) {
      timesByColumn[i] = (noteSeqByColumn[i] || []).map((note) => note[1]);
    }
    const IList = [];
    for (let i = 0; i < tailSeq.length; i += 1) {
      const [k, hI, tI] = tailSeq[i];
      const [, hJ] = findNextNoteInColumn2([k, hI, tI], timesByColumn[k], noteSeqByColumn);
      const I_h = 1e-3 * Math.abs(tI - hI - 80) / x;
      const I_t = 1e-3 * Math.abs(hJ - tI - 80) / x;
      IList.push(2 / (2 + Math.exp(-5 * (I_h - 0.75)) + Math.exp(-5 * (I_t - 0.75))));
    }
    for (let i = 0; i < tailSeq.length - 1; i += 1) {
      const tStart = tailSeq[i][2];
      const tEnd = tailSeq[i + 1][2];
      const leftIdx = bisectLeft2(baseCorners, tStart);
      const rightIdx = bisectLeft2(baseCorners, tEnd);
      if (leftIdx >= rightIdx) continue;
      const deltaR = 1e-3 * (tEnd - tStart);
      const rValue = 0.08 * deltaR ** -0.5 * x ** -1 * (1 + 0.8 * (IList[i] + IList[i + 1]));
      for (let idx = leftIdx; idx < rightIdx; idx += 1) {
        RStep[idx] = rValue;
      }
    }
    return smoothOnCorners2(baseCorners, RStep, 500, 1e-3, "sum");
  }
  function computeCAndKs4(K, noteSeq, keyUsage, baseCorners) {
    const noteHitTimes = noteSeq.map((n) => n[1]).sort((a, b) => a - b);
    const noteHitTimesV2 = noteSeq.flatMap((n) => n[2] >= 0 ? [n[1], n[2]] : [n[1]]).sort((a, b) => a - b);
    const CStep = new Float64Array(baseCorners.length);
    const CStepV2 = new Float64Array(baseCorners.length);
    let lo = 0;
    let hi = 0;
    let lo2 = 0;
    let hi2 = 0;
    for (let i = 0; i < baseCorners.length; i += 1) {
      const s = baseCorners[i];
      const low = s - 500;
      const high = s + 500;
      while (lo < noteHitTimes.length && noteHitTimes[lo] < low) {
        lo += 1;
      }
      while (hi < noteHitTimes.length && noteHitTimes[hi] < high) {
        hi += 1;
      }
      CStep[i] = hi - lo;
      while (lo2 < noteHitTimesV2.length && noteHitTimesV2[lo2] < low) {
        lo2 += 1;
      }
      while (hi2 < noteHitTimesV2.length && noteHitTimesV2[hi2] < high) {
        hi2 += 1;
      }
      CStepV2[i] = hi2 - lo2;
    }
    const KsStep = new Float64Array(baseCorners.length);
    for (let i = 0; i < baseCorners.length; i += 1) {
      let count = 0;
      for (let k = 0; k < K; k += 1) {
        if (keyUsage[k][i]) count += 1;
      }
      KsStep[i] = Math.max(count, 1);
    }
    return { CStep, CStepV2, KsStep };
  }
  function raoQuadraticEntropyLog2(values, logIterations) {
    if (values.length === 0) return 0;
    const counts = /* @__PURE__ */ new Map();
    for (const v of values) counts.set(v, (counts.get(v) ?? 0) + 1);
    const unique = [...counts.keys()];
    const total = values.length;
    const p = unique.map((k) => counts.get(k) / total);
    const n = unique.length;
    let q = 0;
    for (let i = 0; i < n; i += 1) {
      for (let j = 0; j < n; j += 1) {
        let acc = Math.abs(unique[i] - unique[j]);
        for (let k = 0; k < logIterations; k += 1) {
          acc = Math.log(1 + acc);
        }
        q += p[i] * p[j] * acc;
      }
    }
    return q;
  }
  function computeVariety2(noteSeq, noteSeqByColumn, keyCount) {
    const tailSorted = [...noteSeq].sort((a, b) => a[2] - b[2]);
    const headGaps = [];
    for (let i = 0; i < noteSeq.length - 1; i += 1) {
      headGaps.push(noteSeq[i + 1][1] - noteSeq[i][1]);
    }
    const tailGaps = [];
    for (let i = 0; i < tailSorted.length - 1; i += 1) {
      tailGaps.push(tailSorted[i + 1][2] - tailSorted[i][2]);
    }
    const headVariety = raoQuadraticEntropyLog2(headGaps, 1);
    const tailVariety = raoQuadraticEntropyLog2(tailGaps, 1);
    const headGapsNew = [];
    for (let k = 0; k < keyCount; k += 1) {
      const heads = noteSeqByColumn[k] || [];
      for (let i = 0; i < heads.length - 1; i += 1) {
        headGapsNew.push(heads[i + 1][1] - heads[i][1]);
      }
    }
    const colVariety = 2.5 * raoQuadraticEntropyLog2(headGapsNew, 2);
    return 0.5 * headVariety + 0.11 * tailVariety + 0.45 * colVariety;
  }
  function computeSwitches2(noteSeq, tailSeq, allCorners, ksArr, dAll) {
    const heads = noteSeq.map((n) => n[1]);
    const idxList = heads.map((h) => bisectLeft2(allCorners, h));
    const nHead = idxList.length > 1 ? idxList.length - 1 : 0;
    const ksArrAtNote = [];
    const weightsAtNote = [];
    for (let i = 0; i < nHead; i += 1) {
      ksArrAtNote.push(ksArr[idxList[i]]);
      weightsAtNote.push(dAll[idxList[i]]);
    }
    const headGaps = [];
    for (let i = 0; i < heads.length - 1; i += 1) {
      headGaps.push(heads[i + 1] - heads[i]);
    }
    const numHeadGaps = headGaps.length;
    const avgs = new Array(numHeadGaps);
    for (let i = 0; i < numHeadGaps; i += 1) {
      const start = Math.max(0, i - 50);
      const end = Math.min(i + 50, numHeadGaps - 1);
      let sum = 0;
      for (let j = start; j <= end; j += 1) sum += headGaps[j];
      avgs[i] = sum / (end - start + 1);
    }
    let signatureHead = 0;
    for (let i = 0; i < numHeadGaps; i += 1) {
      signatureHead += Math.sqrt(headGaps[i] / avgs[i] / numHeadGaps * weightsAtNote[i]) * Math.pow(ksArrAtNote[i], 0.25);
    }
    let sumRefHead = 0;
    for (let i = 0; i < numHeadGaps; i += 1) {
      sumRefHead += headGaps[i] / avgs[i] * weightsAtNote[i];
    }
    const refSignatureHead = Math.sqrt(sumRefHead);
    const tails = tailSeq.map((n) => n[2]);
    const idxListTails = tails.map((t) => bisectLeft2(allCorners, t));
    const nTail = idxListTails.length > 1 ? idxListTails.length - 1 : 0;
    const ksArrAtTail = [];
    const weightsAtTail = [];
    for (let i = 0; i < nTail; i += 1) {
      ksArrAtTail.push(ksArr[idxListTails[i]]);
      weightsAtTail.push(dAll[idxListTails[i]]);
    }
    const tailGaps = [];
    for (let i = 0; i < tails.length - 1; i += 1) {
      tailGaps.push(tails[i + 1] - tails[i]);
    }
    let signatureTail = 0;
    let refSignatureTail = 0;
    if (tails.length > 0 && tails[tails.length - 1] > tails[0] && tailGaps.length > 0) {
      const numTailGaps = tailGaps.length;
      const avgsTail = new Array(numTailGaps);
      for (let i = 0; i < numTailGaps; i += 1) {
        const start = Math.max(0, i - 50);
        const end = Math.min(i + 50, numTailGaps - 1);
        let sum = 0;
        for (let j = start; j <= end; j += 1) sum += tailGaps[j];
        avgsTail[i] = sum / (end - start + 1);
      }
      for (let i = 0; i < numTailGaps; i += 1) {
        signatureTail += Math.sqrt(tailGaps[i] / avgsTail[i] / numTailGaps * weightsAtTail[i]) * Math.pow(ksArrAtTail[i], 0.25);
      }
      let sumRefTail = 0;
      for (let i = 0; i < numTailGaps; i += 1) {
        sumRefTail += tailGaps[i] / avgsTail[i] * weightsAtTail[i];
      }
      refSignatureTail = Math.sqrt(sumRefTail);
    }
    const numerator = signatureHead * numHeadGaps + signatureTail * tailGaps.length;
    const denominator = refSignatureHead * numHeadGaps + refSignatureTail * tailGaps.length;
    return numerator / denominator / 2 + 0.5;
  }
  function calculate2(osuText, speedRate = 1, odFlag = null, cvtFlag = null, options = {}, parsed = null) {
    const withGraph = options?.withGraph === true;
    const {
      status,
      x,
      K,
      T,
      noteSeq,
      noteSeqByColumn,
      lnSeq,
      tailSeq,
      lnRatio,
      columnCount: columnCount2,
      totalNotes: rawTotalNotes
    } = preprocessFile3(osuText, speedRate, odFlag, cvtFlag, parsed);
    if (status === "Fail") return -1;
    if (status === "NotMania") return -2;
    if (!noteSeq.length || K <= 0) return -1;
    const { allCorners, baseCorners, ACorners } = getCorners3(T, noteSeq);
    const keyUsage = getKeyUsage3(K, T, noteSeq, baseCorners);
    const activeColumns = baseCorners.map((_, i) => {
      const active = [];
      for (let k = 0; k < K; k += 1) {
        if (keyUsage[k][i]) active.push(k);
      }
      return active;
    });
    const keyUsage400 = getKeyUsage4004(K, T, noteSeq, baseCorners);
    const anchor = computeAnchor3(K, keyUsage400, baseCorners);
    const { deltaKs, Jbar: JbarBase } = computeJbar4(K, x, noteSeqByColumn, baseCorners);
    const Jbar = interpValues2(allCorners, baseCorners, JbarBase);
    const XbarBase = computeXbar3(K, x, noteSeqByColumn, activeColumns, baseCorners);
    const Xbar = interpValues2(allCorners, baseCorners, XbarBase);
    const lnRep = lnBodiesCountSparseRepresentation2(lnSeq, T);
    const PbarBase = computePbar4(x, noteSeq, lnRep, anchor, baseCorners);
    const Pbar = interpValues2(allCorners, baseCorners, PbarBase);
    const AbarBase = computeAbar3(K, activeColumns, deltaKs, ACorners, baseCorners);
    const Abar = interpValues2(allCorners, ACorners, AbarBase);
    const RbarBase = computeRbar2(K, x, noteSeqByColumn, tailSeq, baseCorners);
    const Rbar = interpValues2(allCorners, baseCorners, RbarBase);
    const { CStep, CStepV2, KsStep } = computeCAndKs4(K, noteSeq, keyUsage, baseCorners);
    const CArr = stepInterp4(allCorners, baseCorners, CStep);
    const CArrV2 = stepInterp4(allCorners, baseCorners, CStepV2);
    const KsArr = stepInterp4(allCorners, baseCorners, KsStep);
    const DAll = new Array(allCorners.length).fill(0);
    for (let i = 0; i < allCorners.length; i += 1) {
      const leftPart = 0.4 * (Abar[i] ** (3 / KsArr[i]) * Math.min(Jbar[i], 8 + 0.85 * Jbar[i])) ** 1.5;
      const rightPart = 0.6 * (Abar[i] ** (2 / 3) * (0.8 * Pbar[i] + Rbar[i] * 35 / (CArr[i] + 8))) ** 1.5;
      const SAll = (leftPart + rightPart) ** (2 / 3);
      const TAll = Abar[i] ** (3 / KsArr[i]) * Xbar[i] / (Xbar[i] + SAll + 1);
      DAll[i] = 2.7 * SAll ** 0.5 * TAll ** 1.5 + SAll * 0.27;
    }
    const gaps = new Array(allCorners.length).fill(0);
    gaps[0] = (allCorners[1] - allCorners[0]) / 2;
    gaps[gaps.length - 1] = (allCorners[allCorners.length - 1] - allCorners[allCorners.length - 2]) / 2;
    for (let i = 1; i < allCorners.length - 1; i += 1) {
      gaps[i] = (allCorners[i + 1] - allCorners[i - 1]) / 2;
    }
    const effectiveWeights = (options?.classicMod === true ? CArr : CArrV2).map((c, i) => c * gaps[i]);
    const sortedIndices = DAll.map((_, i) => i).sort((a, b) => DAll[a] - DAll[b]);
    const DSorted = sortedIndices.map((i) => DAll[i]);
    const wSorted = sortedIndices.map((i) => effectiveWeights[i]);
    const cumWeights = new Array(wSorted.length).fill(0);
    let running = 0;
    for (let i = 0; i < wSorted.length; i += 1) {
      running += wSorted[i];
      cumWeights[i] = running;
    }
    const totalWeight = cumWeights[cumWeights.length - 1];
    const normCumWeights = cumWeights.map((w) => w / totalWeight);
    const percentileIndices = targetPercentiles2.map((p) => bisectLeft2(normCumWeights, p));
    const firstGroup = percentileIndices.slice(0, 4).map((idx) => DSorted[Math.min(idx, DSorted.length - 1)]);
    const secondGroup = percentileIndices.slice(4, 8).map((idx) => DSorted[Math.min(idx, DSorted.length - 1)]);
    const percentile93 = firstGroup.reduce((acc, v) => acc + v, 0) / firstGroup.length;
    const percentile83 = secondGroup.reduce((acc, v) => acc + v, 0) / secondGroup.length;
    let num = 0;
    let den = 0;
    for (let i = 0; i < DSorted.length; i += 1) {
      num += DSorted[i] ** 5 * wSorted[i];
      den += wSorted[i];
    }
    const weightedMean = (num / den) ** (1 / 5);
    let sr = 0.88 * percentile93 * 0.25 + 0.94 * percentile83 * 0.2 + weightedMean * 0.55;
    let lnLengthTerm = 0;
    for (const [, h, t] of lnSeq) {
      lnLengthTerm += Math.min(t - h, 1e3) / 200;
    }
    const totalNotes = noteSeq.length + 0.5 * lnLengthTerm;
    const overrideLengthFactor = Number(options?.lengthFactorOverride);
    const lengthFactor = Number.isFinite(overrideLengthFactor) && overrideLengthFactor > 0 ? overrideLengthFactor : totalNotes / (totalNotes + 60);
    sr *= lengthFactor;
    sr = rescaleHigh2(sr);
    sr *= 0.975;
    let ppMetrics = null;
    if (options?.withPpMetrics === true) {
      let varianceSumTop = 0;
      for (let i = 0; i < DSorted.length; i += 1) {
        varianceSumTop += Math.pow(Math.pow(DSorted[i], 8) - Math.pow(weightedMean, 8), 2) * wSorted[i];
      }
      const weightedVariance = Math.pow(varianceSumTop / den, 1 / 8);
      const spikiness = den > 0 && weightedMean > 0 ? Math.sqrt(weightedVariance) / weightedMean : 0;
      const switches = computeSwitches2(noteSeq, tailSeq, allCorners, KsArr, DAll);
      const variety = computeVariety2(noteSeq, noteSeqByColumn, K);
      const accScalar = 0.5 * spikiness + 0.5 * switches;
      ppMetrics = { star: sr, variety, accScalar, totalNotes: rawTotalNotes, spikiness, switches };
    }
    if (withGraph) {
      const DPre = applyProximityEnvelope2(allCorners, DAll, noteSeq);
      const DGraph = smoothDForGraph2(allCorners, DPre, noteSeq);
      const result = {
        star: sr,
        lnRatio,
        columnCount: columnCount2,
        totalNotes,
        graph: {
          times: Array.from(allCorners),
          values: DGraph
        }
      };
      if (ppMetrics) result.ppMetrics = ppMetrics;
      return result;
    }
    if (options?.withMeta === true) {
      return { star: sr, lnRatio, columnCount: columnCount2, totalNotes };
    }
    if (ppMetrics) {
      return { star: sr, lnRatio, columnCount: columnCount2, ppMetrics };
    }
    return [sr, lnRatio, columnCount2];
  }

  // engine/livedan/js/lib/rework/sunnyWindowAlgorithm.js
  var BREAK_ZERO_THRESHOLD_MS3 = 400;
  var GRAPH_RESAMPLE_INTERVAL_MS3 = 100;
  var SMOOTH_SIGMA_MS3 = 800;
  function bisectLeft3(arr, target) {
    let lo = 0;
    let hi = arr.length;
    while (lo < hi) {
      const mid = lo + hi >> 1;
      if (arr[mid] < target) lo = mid + 1;
      else hi = mid;
    }
    return lo;
  }
  function bisectRight5(arr, target) {
    let lo = 0;
    let hi = arr.length;
    while (lo < hi) {
      const mid = lo + hi >> 1;
      if (arr[mid] <= target) lo = mid + 1;
      else hi = mid;
    }
    return lo;
  }
  function cumulativeSum3(x, f) {
    const F = new Float64Array(x.length);
    for (let i = 1; i < x.length; i += 1) {
      F[i] = F[i - 1] + f[i - 1] * (x[i] - x[i - 1]);
    }
    return F;
  }
  function queryCumsum3(q, x, F, f) {
    if (q <= x[0]) return 0;
    if (q >= x[x.length - 1]) return F[F.length - 1];
    const i = bisectRight5(x, q) - 1;
    return F[i] + f[i] * (q - x[i]);
  }
  function smoothOnCorners3(x, f, window, scale = 1, mode = "sum") {
    const F = cumulativeSum3(x, f);
    const g = new Float64Array(f.length);
    for (let i = 0; i < x.length; i += 1) {
      const s = x[i];
      const a = Math.max(s - window, x[0]);
      const b = Math.min(s + window, x[x.length - 1]);
      const val = queryCumsum3(b, x, F, f) - queryCumsum3(a, x, F, f);
      if (mode === "avg") {
        g[i] = b - a > 0 ? val / (b - a) : 0;
      } else {
        g[i] = scale * val;
      }
    }
    return g;
  }
  function interpValues3(newX, oldX, oldVals) {
    const out = new Float64Array(newX.length);
    let idx = 0;
    for (let i = 0; i < newX.length; i += 1) {
      const x = newX[i];
      if (x <= oldX[0]) {
        out[i] = oldVals[0];
        continue;
      }
      if (x >= oldX[oldX.length - 1]) {
        out[i] = oldVals[oldVals.length - 1];
        continue;
      }
      while (idx + 1 < oldX.length && oldX[idx + 1] < x) {
        idx += 1;
      }
      const x0 = oldX[idx];
      const x1 = oldX[idx + 1];
      const y0 = oldVals[idx];
      const y1 = oldVals[idx + 1];
      if (x1 === x0) {
        out[i] = y0;
        continue;
      }
      const t = (x - x0) / (x1 - x0);
      out[i] = y0 + t * (y1 - y0);
    }
    return out;
  }
  function stepInterp5(newX, oldX, oldVals) {
    const out = new Float64Array(newX.length);
    let idx = 0;
    for (let i = 0; i < newX.length; i += 1) {
      const x = newX[i];
      while (idx + 1 < oldX.length && oldX[idx + 1] <= x) {
        idx += 1;
      }
      const clamped = Math.max(0, Math.min(idx, oldVals.length - 1));
      out[i] = oldVals[clamped];
    }
    return out;
  }
  function gaussianFilter1d3(data, sigmaSamples) {
    if (!Number.isFinite(sigmaSamples) || sigmaSamples <= 0) {
      return Array.from(data);
    }
    const radius = Math.max(1, Math.trunc(4 * sigmaSamples + 0.5));
    const kernelSize = radius * 2 + 1;
    const kernel = new Float64Array(kernelSize);
    let kernelSum = 0;
    for (let i = -radius; i <= radius; i += 1) {
      const v = Math.exp(-0.5 * (i / sigmaSamples) ** 2);
      kernel[i + radius] = v;
      kernelSum += v;
    }
    for (let i = 0; i < kernelSize; i += 1) {
      kernel[i] /= kernelSum;
    }
    const padded = new Float64Array(data.length + radius * 2);
    for (let i = 0; i < data.length; i += 1) {
      padded[i + radius] = data[i];
    }
    const out = new Float64Array(data.length);
    for (let i = 0; i < data.length; i += 1) {
      let acc = 0;
      for (let k = 0; k < kernelSize; k += 1) {
        acc += padded[i + k] * kernel[k];
      }
      out[i] = acc;
    }
    return Array.from(out);
  }
  function rescaleHigh3(sr) {
    if (sr <= 9) return sr;
    return 9 + (sr - 9) * (1 / 1.2);
  }
  function mergeByHead3(a, b) {
    const result = [];
    let i = 0;
    let j = 0;
    while (i < a.length && j < b.length) {
      if (a[i][1] <= b[j][1]) {
        result.push(a[i]);
        i += 1;
      } else {
        result.push(b[j]);
        j += 1;
      }
    }
    while (i < a.length) {
      result.push(a[i]);
      i += 1;
    }
    while (j < b.length) {
      result.push(b[j]);
      j += 1;
    }
    return result;
  }
  function findNextNoteInColumn3(note, times, noteSeqByColumn) {
    const k = note[0];
    const h = note[1];
    const idx = bisectLeft3(times, h);
    return idx + 1 < noteSeqByColumn[k].length ? noteSeqByColumn[k][idx + 1] : [0, 1e9, 1e9];
  }
  function cloneOsuParser3(src) {
    const p = new OsuFileParser2("");
    p.od = src.od;
    p.columnCount = src.columnCount;
    p.columns = [...src.columns];
    p.noteStarts = [...src.noteStarts];
    p.noteEnds = [...src.noteEnds];
    p.noteTypes = [...src.noteTypes];
    p.gameMode = src.gameMode;
    p.status = src.status;
    p.lnRatio = src.lnRatio;
    p.metaData = { ...src.metaData };
    p.breaks = src.breaks.map((b) => [...b]);
    p.objectIntervals = src.objectIntervals.map((o) => [...o]);
    p.timingPoints = src.timingPoints.map((tp) => [...tp]);
    return p;
  }
  function preprocessFile4(osuText, speedRate, odFlag, cvtFlag, enableAnalyzeLN = false, parsed = null) {
    const needsConvert = Boolean(cvtFlag) && (String(cvtFlag).includes("IN") || String(cvtFlag).includes("HO"));
    const pObj = parsed ? needsConvert ? cloneOsuParser3(parsed) : parsed : (() => {
      const p2 = new OsuFileParser2(osuText);
      p2.process();
      return p2;
    })();
    let p = pObj.getParsedData();
    let lnRatio;
    if (cvtFlag) {
      if (String(cvtFlag).includes("IN")) {
        try {
          pObj.modIN();
        } catch {
        }
      }
      if (String(cvtFlag).includes("HO")) {
        try {
          pObj.modHO();
        } catch {
        }
      }
    }
    if (!parsed) {
      pObj.noteTimes = pObj.getNoteTimes();
      pObj.objectIntervals = pObj.getObjectIntervals();
    }
    p = pObj.getParsedData();
    lnRatio = pObj.getLNRatio();
    const columnCount2 = pObj.getColumnCount();
    if (p.status === "Fail") {
      return {
        status: "Fail",
        x: 0,
        K: 0,
        T: 0,
        noteSeq: [],
        noteSeqByColumn: [],
        lnSeq: [],
        tailSeq: [],
        lnSeqByColumn: [],
        lnRatio,
        columnCount: columnCount2,
        typePercentageData: null,
        lnPartsRatio: 0
      };
    }
    if (p.status === "NotMania") {
      return {
        status: "NotMania",
        x: 0,
        K: 0,
        T: 0,
        noteSeq: [],
        noteSeqByColumn: [],
        lnSeq: [],
        tailSeq: [],
        lnSeqByColumn: [],
        lnRatio,
        columnCount: columnCount2,
        typePercentageData: null,
        lnPartsRatio: 0
      };
    }
    if (lnRatio <= 0) {
      return {
        status: "NoLN",
        x: 0,
        K: 0,
        T: 0,
        noteSeq: [],
        noteSeqByColumn: [],
        lnSeq: [],
        tailSeq: [],
        lnSeqByColumn: [],
        lnRatio,
        columnCount: columnCount2,
        typePercentageData: null,
        lnPartsRatio: 0
      };
    }
    let od = 0;
    if (odFlag == null) {
      od = p.od;
    } else if (odFlag === "HR") {
      od = 6.462 + 0.715 * p.od;
    } else if (odFlag === "EZ") {
      od = -20.761 + 2.566 * p.od;
    } else {
      od = Number.parseFloat(odFlag);
    }
    const timeScale = speedRate !== 0 ? 1 / speedRate : 1;
    function calcTypeMixLength(p2) {
      const noteSeq2 = [];
      for (let i = 0; i < p2.columns.length; i += 1) {
        const k = p2.columns[i];
        let h = p2.noteStarts[i];
        let t = (p2.noteTypes[i] & 128) !== 0 ? p2.noteEnds[i] : -1;
        h = Math.floor(h * timeScale);
        t = t >= 0 ? Math.floor(t * timeScale) : t;
        noteSeq2.push([k, h, t]);
      }
      return getCuttedNoteSeq2(noteSeq2).length;
    }
    function getTypePercentageData(p2, HB_NoteSeq, osuText2, speedRate2, odFlag2, cvtFlag2, parsed2 = null) {
      const Mix_Length = calcTypeMixLength(p2);
      const HB_Length = HB_NoteSeq.length;
      const LNParts2 = getLNParts2(true, osuText2, speedRate2, odFlag2, cvtFlag2, parsed2);
      const LN_NoteSeq = [];
      for (let LNPartsIndex = 0; LNPartsIndex < LNParts2.length; LNPartsIndex++) {
        for (let i = LNParts2[LNPartsIndex][0]; i <= LNParts2[LNPartsIndex][1]; i += 1) {
          const k = p2.columns[i];
          let h = p2.noteStarts[i];
          let t = (p2.noteTypes[i] & 128) !== 0 ? p2.noteEnds[i] : -1;
          h = Math.floor(h * timeScale);
          t = t >= 0 ? Math.floor(t * timeScale) : t;
          LN_NoteSeq.push([k, h, t]);
        }
      }
      const LN_Length = getCuttedNoteSeq2(LN_NoteSeq).length;
      return [
        ["All", p2.columns.length],
        ["RC", p2.columns.length - Mix_Length],
        ["Mix", Mix_Length - HB_Length],
        ["HB", HB_Length - LN_Length],
        ["LN", LN_Length]
      ];
    }
    const LNParts = getLNParts2(false, osuText, speedRate, odFlag, cvtFlag, parsed);
    const shouldCalcData = enableAnalyzeLN;
    if (LNParts.length <= 0) {
      return {
        status: "NoLN",
        x: 0,
        K: 0,
        T: 0,
        noteSeq: [],
        noteSeqByColumn: [],
        lnSeq: [],
        tailSeq: [],
        lnSeqByColumn: [],
        lnRatio,
        columnCount: columnCount2,
        typePercentageData: shouldCalcData ? getTypePercentageData(p, [], osuText, speedRate, odFlag, cvtFlag, parsed) : null,
        lnPartsRatio: 0
      };
    }
    const noteSeq_Temp = [];
    for (let LNPartsIndex = 0; LNPartsIndex < LNParts.length; LNPartsIndex++) {
      for (let i = LNParts[LNPartsIndex][0]; i <= LNParts[LNPartsIndex][1]; i += 1) {
        const k = p.columns[i];
        let h = p.noteStarts[i];
        let t = (p.noteTypes[i] & 128) !== 0 ? p.noteEnds[i] : -1;
        h = Math.floor(h * timeScale);
        t = t >= 0 ? Math.floor(t * timeScale) : t;
        noteSeq_Temp.push([k, h, t]);
      }
    }
    const noteSeq = getCuttedNoteSeq2(noteSeq_Temp);
    const typePercentageData = shouldCalcData ? getTypePercentageData(p, noteSeq, osuText, speedRate, odFlag, cvtFlag, parsed) : null;
    if (noteSeq.length <= 0) {
      return {
        status: "NoLN",
        x: 0,
        K: 0,
        T: 0,
        noteSeq: [],
        noteSeqByColumn: [],
        lnSeq: [],
        tailSeq: [],
        lnSeqByColumn: [],
        lnRatio,
        columnCount: columnCount2,
        typePercentageData,
        lnPartsRatio: 0
      };
    }
    let x = 0.3 * Math.sqrt((64.5 - Math.ceil(od * 3)) / 500);
    x = Math.min(x, 0.6 * (x - 0.09) + 0.09);
    noteSeq.sort((a, b) => {
      if (a[1] !== b[1]) return a[1] - b[1];
      return a[0] - b[0];
    });
    const K = p.columnCount;
    const noteSeqByColumn = Array.from({ length: K }, () => []);
    for (const n of noteSeq) {
      const col = n[0];
      if (col >= 0 && col < K) noteSeqByColumn[col].push(n);
    }
    const lnSeq = noteSeq.filter((n) => n[2] >= 0);
    const tailSeq = [...lnSeq].sort((a, b) => a[2] - b[2]);
    const lnSeqByColumn = Array.from({ length: K }, () => []);
    for (const n of lnSeq) {
      const col = n[0];
      if (col >= 0 && col < K) lnSeqByColumn[col].push(n);
    }
    const maxHead = noteSeq.length ? Math.max(...noteSeq.map((n) => n[1])) : 0;
    const maxTail = noteSeq.length ? Math.max(...noteSeq.map((n) => n[2])) : 0;
    const T = Math.max(maxHead, maxTail) + 1;
    return {
      status: "OK",
      x,
      K,
      T,
      noteSeq,
      noteSeqByColumn,
      lnSeq,
      tailSeq,
      lnSeqByColumn,
      lnRatio,
      columnCount: columnCount2,
      typePercentageData,
      lnPartsRatio: noteSeq.length / p.columns.length
    };
  }
  function getCorners4(T, noteSeq) {
    const cornersBase = /* @__PURE__ */ new Set();
    for (const [, h, t] of noteSeq) {
      cornersBase.add(h);
      if (t >= 0) cornersBase.add(t);
    }
    const copyBase = [...cornersBase];
    for (const s of copyBase) {
      cornersBase.add(s + 501);
      cornersBase.add(s - 499);
      cornersBase.add(s + 1);
    }
    cornersBase.add(0);
    cornersBase.add(T);
    const baseCorners = [...cornersBase].filter((s) => s >= 0 && s <= T).sort((a, b) => a - b);
    const cornersA = /* @__PURE__ */ new Set();
    for (const [, h, t] of noteSeq) {
      cornersA.add(h);
      if (t >= 0) cornersA.add(t);
    }
    const copyA = [...cornersA];
    for (const s of copyA) {
      cornersA.add(s + 1e3);
      cornersA.add(s - 1e3);
    }
    cornersA.add(0);
    cornersA.add(T);
    const ACorners = [...cornersA].filter((s) => s >= 0 && s <= T).sort((a, b) => a - b);
    const allCorners = [.../* @__PURE__ */ new Set([...baseCorners, ...ACorners])].sort((a, b) => a - b);
    return { allCorners, baseCorners, ACorners };
  }
  function getKeyUsage4(K, T, noteSeq, baseCorners) {
    const keyUsage = {};
    for (let k = 0; k < K; k += 1) {
      keyUsage[k] = new Array(baseCorners.length).fill(false);
    }
    for (const [k, h, t] of noteSeq) {
      const startTime = Math.max(h - 150, 0);
      const endTime = t < 0 ? h + 150 : Math.min(t + 150, T - 1);
      const leftIdx = bisectLeft3(baseCorners, startTime);
      const rightIdx = bisectLeft3(baseCorners, endTime);
      for (let idx = leftIdx; idx < rightIdx; idx += 1) {
        keyUsage[k][idx] = true;
      }
    }
    return keyUsage;
  }
  function getKeyUsage4005(K, T, noteSeq, baseCorners) {
    const keyUsage400 = {};
    for (let k = 0; k < K; k += 1) {
      keyUsage400[k] = new Array(baseCorners.length).fill(0);
    }
    for (const [k, h, t] of noteSeq) {
      const startTime = Math.max(h, 0);
      const endTime = t < 0 ? h : Math.min(t, T - 1);
      const left400Idx = bisectLeft3(baseCorners, startTime - 400);
      const leftIdx = bisectLeft3(baseCorners, startTime);
      const rightIdx = bisectLeft3(baseCorners, endTime);
      const right400Idx = bisectLeft3(baseCorners, endTime + 400);
      for (let idx = leftIdx; idx < rightIdx; idx += 1) {
        keyUsage400[k][idx] += 3.75 + Math.min(endTime - startTime, 1500) / 150;
      }
      for (let idx = left400Idx; idx < leftIdx; idx += 1) {
        keyUsage400[k][idx] += 3.75 - 3.75 / 400 ** 2 * (baseCorners[idx] - startTime) ** 2;
      }
      for (let idx = rightIdx; idx < right400Idx; idx += 1) {
        keyUsage400[k][idx] += 3.75 - 3.75 / 400 ** 2 * Math.abs(baseCorners[idx] - endTime) ** 2;
      }
    }
    return keyUsage400;
  }
  function computeAnchor4(K, keyUsage400, baseCorners) {
    const anchor = new Array(baseCorners.length).fill(0);
    for (let idx = 0; idx < baseCorners.length; idx += 1) {
      const counts = new Array(K).fill(0).map((_, k) => keyUsage400[k][idx]);
      counts.sort((a, b) => b - a);
      const nonZeroCounts = counts.filter((v) => v !== 0);
      if (nonZeroCounts.length > 1) {
        let walk = 0;
        let maxWalk = 0;
        for (let i = 0; i < nonZeroCounts.length - 1; i += 1) {
          walk += nonZeroCounts[i] * (1 - 4 * (0.5 - nonZeroCounts[i + 1] / nonZeroCounts[i]) ** 2);
          maxWalk += nonZeroCounts[i];
        }
        anchor[idx] = walk / maxWalk;
      } else {
        anchor[idx] = 0;
      }
    }
    for (let i = 0; i < anchor.length; i += 1) {
      anchor[i] = 1 + Math.min(anchor[i] - 0.18, 5 * (anchor[i] - 0.22) ** 3);
    }
    return anchor;
  }
  function lnBodiesCountSparseRepresentation3(lnSeq, T) {
    const diff = /* @__PURE__ */ new Map();
    for (const [, h, t] of lnSeq) {
      const t0 = Math.min(h + 60, t);
      const t1 = Math.min(h + 120, t);
      diff.set(t0, (diff.get(t0) || 0) + 1.3);
      diff.set(t1, (diff.get(t1) || 0) + (-1.3 + 1));
      diff.set(t, (diff.get(t) || 0) - 1);
    }
    const pointsSet = /* @__PURE__ */ new Set([0, T]);
    for (const k of diff.keys()) pointsSet.add(k);
    const points = [...pointsSet].sort((a, b) => a - b);
    const values = [];
    const cumsum = [0];
    let curr = 0;
    for (let i = 0; i < points.length - 1; i += 1) {
      const t = points[i];
      if (diff.has(t)) curr += diff.get(t);
      const v = Math.min(curr, 2.5 + 0.5 * curr);
      values.push(v);
      const segLength = points[i + 1] - points[i];
      cumsum.push(cumsum[cumsum.length - 1] + segLength * v);
    }
    return { points, cumsum, values };
  }
  function lnSum3(a, b, lnRep) {
    const { points, cumsum, values } = lnRep;
    const i = bisectRight5(points, a) - 1;
    const j = bisectRight5(points, b) - 1;
    if (i === j) {
      return (b - a) * values[i];
    }
    let total = 0;
    total += (points[i + 1] - a) * values[i];
    total += cumsum[j] - cumsum[i + 1];
    total += (b - points[j]) * values[j];
    return total;
  }
  function computeJbar5(K, x, noteSeqByColumn, baseCorners) {
    const jackNerfer3 = (delta) => 1 - 7e-5 * (0.15 + Math.abs(delta - 0.08)) ** -4;
    const Jks = {};
    const deltaKs = {};
    for (let k = 0; k < K; k += 1) {
      Jks[k] = new Array(baseCorners.length).fill(0);
      deltaKs[k] = new Array(baseCorners.length).fill(1e9);
    }
    for (let k = 0; k < K; k += 1) {
      const notes = noteSeqByColumn[k] || [];
      for (let i = 0; i < notes.length - 1; i += 1) {
        const start = notes[i][1];
        const end = notes[i + 1][1];
        const leftIdx = bisectLeft3(baseCorners, start);
        const rightIdx = bisectLeft3(baseCorners, end);
        if (leftIdx >= rightIdx) continue;
        const delta = 1e-3 * (end - start);
        const val = delta ** -1 * (delta + 0.11 * x ** 0.25) ** -1;
        const jVal = val * jackNerfer3(delta);
        for (let idx = leftIdx; idx < rightIdx; idx += 1) {
          Jks[k][idx] = jVal;
          deltaKs[k][idx] = delta;
        }
      }
    }
    const JbarKs = {};
    for (let k = 0; k < K; k += 1) {
      JbarKs[k] = smoothOnCorners3(baseCorners, Jks[k], 500, 1e-3, "sum");
    }
    const Jbar = new Array(baseCorners.length).fill(0);
    for (let i = 0; i < baseCorners.length; i += 1) {
      let num = 0;
      let den = 0;
      for (let k = 0; k < K; k += 1) {
        const v = JbarKs[k][i];
        const w = 1 / deltaKs[k][i];
        num += Math.max(v, 0) ** 5 * w;
        den += w;
      }
      const raw = num / Math.max(1e-9, den);
      Jbar[i] = raw ** (1 / 5);
    }
    return { deltaKs, Jbar };
  }
  function computeXbar4(K, x, noteSeqByColumn, activeColumns, baseCorners) {
    const crossMatrix2 = [
      [-1],
      [0.075, 0.075],
      [0.125, 0.05, 0.125],
      [0.125, 0.125, 0.125, 0.125],
      [0.175, 0.25, 0.05, 0.25, 0.175],
      [0.175, 0.25, 0.175, 0.175, 0.25, 0.175],
      [0.225, 0.35, 0.25, 0.05, 0.25, 0.35, 0.225],
      [0.225, 0.35, 0.25, 0.225, 0.225, 0.25, 0.35, 0.225],
      [0.275, 0.45, 0.35, 0.25, 0.05, 0.25, 0.35, 0.45, 0.275],
      [0.275, 0.45, 0.35, 0.25, 0.275, 0.275, 0.25, 0.35, 0.45, 0.275],
      [0.325, 0.55, 0.45, 0.35, 0.25, 0.05, 0.25, 0.35, 0.45, 0.55, 0.325]
    ];
    if (K < 1 || K > 10) {
      return new Array(baseCorners.length).fill(0);
    }
    const Xks = {};
    const fastCross = {};
    for (let k = 0; k <= K; k += 1) {
      Xks[k] = new Array(baseCorners.length).fill(0);
      fastCross[k] = new Array(baseCorners.length).fill(0);
    }
    const crossCoeff = crossMatrix2[K];
    for (let k = 0; k <= K; k += 1) {
      let notesInPair = [];
      if (k === 0) {
        notesInPair = noteSeqByColumn[0] || [];
      } else if (k === K) {
        notesInPair = noteSeqByColumn[K - 1] || [];
      } else {
        notesInPair = mergeByHead3(noteSeqByColumn[k - 1] || [], noteSeqByColumn[k] || []);
      }
      for (let i = 1; i < notesInPair.length; i += 1) {
        const start = notesInPair[i - 1][1];
        const end = notesInPair[i][1];
        const idxStart = bisectLeft3(baseCorners, start);
        const idxEnd = bisectLeft3(baseCorners, end);
        if (idxStart >= idxEnd) continue;
        const delta = 1e-3 * (end - start);
        let val = 0.16 * Math.max(x, delta) ** -2;
        const leftActive = activeColumns[Math.min(idxStart, activeColumns.length - 1)] || [];
        const rightActive = activeColumns[Math.min(idxEnd, activeColumns.length - 1)] || [];
        if (!leftActive.includes(k - 1) && !rightActive.includes(k - 1) || !leftActive.includes(k) && !rightActive.includes(k)) {
          val *= 1 - crossCoeff[k];
        }
        const fast = Math.max(0, 0.4 * Math.max(delta, 0.06, 0.75 * x) ** -2 - 80);
        for (let idx = idxStart; idx < idxEnd; idx += 1) {
          Xks[k][idx] = val;
          fastCross[k][idx] = fast;
        }
      }
    }
    const xBase = new Array(baseCorners.length).fill(0);
    for (let i = 0; i < baseCorners.length; i += 1) {
      let sum1 = 0;
      for (let k = 0; k <= K; k += 1) {
        sum1 += Xks[k][i] * crossCoeff[k];
      }
      let sum2 = 0;
      for (let k = 0; k < K; k += 1) {
        sum2 += Math.sqrt(
          fastCross[k][i] * crossCoeff[k] * fastCross[k + 1][i] * crossCoeff[k + 1]
        );
      }
      xBase[i] = sum1 + sum2;
    }
    return smoothOnCorners3(baseCorners, xBase, 500, 1e-3, "sum");
  }
  function computePbar5(x, noteSeq, lnRep, anchor, baseCorners) {
    const streamBooster = (delta) => {
      const expr = 7.5 / delta;
      if (160 < expr && expr < 360) {
        return 1 + 17e-8 * (expr - 160) * (expr - 360) ** 2;
      }
      return 1;
    };
    const pStep = new Array(baseCorners.length).fill(0);
    for (let i = 0; i < noteSeq.length - 1; i += 1) {
      const hL = noteSeq[i][1];
      const hR = noteSeq[i + 1][1];
      const deltaTime = hR - hL;
      if (deltaTime < 1e-9) {
        const spike = 1e3 * (0.02 * (4 / x - 24)) ** 0.25;
        const leftIdx2 = bisectLeft3(baseCorners, hL);
        const rightIdx2 = bisectRight5(baseCorners, hL);
        for (let idx = leftIdx2; idx < rightIdx2; idx += 1) {
          pStep[idx] += spike;
        }
        continue;
      }
      const leftIdx = bisectLeft3(baseCorners, hL);
      const rightIdx = bisectLeft3(baseCorners, hR);
      if (leftIdx >= rightIdx) continue;
      const delta = 1e-3 * deltaTime;
      const v = 1 + 6 * 1e-3 * lnSum3(hL, hR, lnRep);
      const bVal = streamBooster(delta);
      let inc = 0;
      if (delta < 2 * x / 3) {
        inc = delta ** -1 * (0.08 * x ** -1 * (1 - 24 * x ** -1 * (delta - x / 2) ** 2)) ** 0.25 * Math.max(bVal, v);
      } else {
        inc = delta ** -1 * (0.08 * x ** -1 * (1 - 24 * x ** -1 * (x / 6) ** 2)) ** 0.25 * Math.max(bVal, v);
      }
      for (let idx = leftIdx; idx < rightIdx; idx += 1) {
        pStep[idx] += Math.min(inc * anchor[idx], Math.max(inc, inc * 2 - 10));
      }
    }
    return smoothOnCorners3(baseCorners, pStep, 500, 1e-3, "sum");
  }
  function computeAbar4(K, activeColumns, deltaKs, ACorners, baseCorners) {
    const dks = {};
    for (let k = 0; k < K - 1; k += 1) {
      dks[k] = new Array(baseCorners.length).fill(0);
    }
    for (let i = 0; i < baseCorners.length; i += 1) {
      const cols = activeColumns[i] || [];
      for (let j = 0; j < cols.length - 1; j += 1) {
        const k0 = cols[j];
        const k1 = cols[j + 1];
        dks[k0][i] = Math.abs(deltaKs[k0][i] - deltaKs[k1][i]) + 0.4 * Math.max(0, Math.max(deltaKs[k0][i], deltaKs[k1][i]) - 0.11);
      }
    }
    const aStep = new Array(ACorners.length).fill(1);
    for (let i = 0; i < ACorners.length; i += 1) {
      const s = ACorners[i];
      let idx = bisectLeft3(baseCorners, s);
      if (idx >= baseCorners.length) idx = baseCorners.length - 1;
      const cols = activeColumns[idx] || [];
      for (let j = 0; j < cols.length - 1; j += 1) {
        const k0 = cols[j];
        const k1 = cols[j + 1];
        const dVal = dks[k0][idx];
        if (dVal < 0.02) {
          aStep[i] *= Math.min(0.75 + 0.5 * Math.max(deltaKs[k0][idx], deltaKs[k1][idx]), 1);
        } else if (dVal < 0.07) {
          aStep[i] *= Math.min(0.65 + 5 * dVal + 0.5 * Math.max(deltaKs[k0][idx], deltaKs[k1][idx]), 1);
        }
      }
    }
    return smoothOnCorners3(ACorners, aStep, 250, 1, "avg");
  }
  function computeRbar3(K, x, noteSeqByColumn, tailSeq, baseCorners) {
    const RStep = new Array(baseCorners.length).fill(0);
    const timesByColumn = {};
    for (let i = 0; i < K; i += 1) {
      timesByColumn[i] = (noteSeqByColumn[i] || []).map((note) => note[1]);
    }
    const IList = [];
    for (let i = 0; i < tailSeq.length; i += 1) {
      const [k, hI, tI] = tailSeq[i];
      const [, hJ] = findNextNoteInColumn3([k, hI, tI], timesByColumn[k], noteSeqByColumn);
      const I_h = 1e-3 * Math.abs(tI - hI - 80) / x;
      const I_t = 1e-3 * Math.abs(hJ - tI - 80) / x;
      IList.push(2 / (2 + Math.exp(-5 * (I_h - 0.75)) + Math.exp(-5 * (I_t - 0.75))));
    }
    for (let i = 0; i < tailSeq.length - 1; i += 1) {
      const tStart = tailSeq[i][2];
      const tEnd = tailSeq[i + 1][2];
      const leftIdx = bisectLeft3(baseCorners, tStart);
      const rightIdx = bisectLeft3(baseCorners, tEnd);
      if (leftIdx >= rightIdx) continue;
      const deltaR = 1e-3 * (tEnd - tStart);
      const rValue = 0.08 * deltaR ** -0.5 * x ** -1 * (1 + 0.8 * (IList[i] + IList[i + 1]));
      for (let idx = leftIdx; idx < rightIdx; idx += 1) {
        RStep[idx] = rValue;
      }
    }
    return smoothOnCorners3(baseCorners, RStep, 500, 1e-3, "sum");
  }
  function computeCAndKs5(K, noteSeq, keyUsage, baseCorners) {
    const noteHitTimes = noteSeq.map((n) => n[1]).sort((a, b) => a - b);
    const CStep = new Float64Array(baseCorners.length);
    let lo = 0;
    let hi = 0;
    for (let i = 0; i < baseCorners.length; i += 1) {
      const s = baseCorners[i];
      const low = s - 500;
      const high = s + 500;
      while (lo < noteHitTimes.length && noteHitTimes[lo] < low) {
        lo += 1;
      }
      while (hi < noteHitTimes.length && noteHitTimes[hi] < high) {
        hi += 1;
      }
      CStep[i] = hi - lo;
    }
    const KsStep = new Float64Array(baseCorners.length);
    for (let i = 0; i < baseCorners.length; i += 1) {
      let count = 0;
      for (let k = 0; k < K; k += 1) {
        if (keyUsage[k][i]) count += 1;
      }
      KsStep[i] = Math.max(count, 1);
    }
    return { CStep, KsStep };
  }
  function applyProximityEnvelope3(allCorners, DAll, noteSeq) {
    if (!noteSeq.length) {
      return Array.from(DAll);
    }
    const noteTimes = noteSeq.map((n) => Number(n[1])).filter((v) => Number.isFinite(v)).sort((a, b) => a - b);
    if (!noteTimes.length) {
      return Array.from(DAll);
    }
    const proximityFadeMs = 500;
    const out = new Float64Array(allCorners.length);
    for (let i = 0; i < allCorners.length; i += 1) {
      const t = allCorners[i];
      const idx = bisectLeft3(noteTimes, t);
      const after = idx < noteTimes.length ? Math.abs(noteTimes[idx] - t) : Number.POSITIVE_INFINITY;
      const before = idx > 0 ? Math.abs(noteTimes[idx - 1] - t) : Number.POSITIVE_INFINITY;
      const d = Math.min(after, before);
      const ratio = Math.max(0, Math.min(d / proximityFadeMs, 1));
      const envelope = 0.5 * (1 + Math.cos(Math.PI * ratio));
      out[i] = DAll[i] * envelope;
    }
    return Array.from(out);
  }
  function smoothDForGraph3(allCorners, DAll, noteSeq) {
    if (!allCorners.length || !DAll.length) {
      return [];
    }
    const tStart = allCorners[0];
    const tEnd = allCorners[allCorners.length - 1];
    const uniformTimes = [];
    for (let t = tStart; t <= tEnd + GRAPH_RESAMPLE_INTERVAL_MS3; t += GRAPH_RESAMPLE_INTERVAL_MS3) {
      uniformTimes.push(t);
    }
    const noteTimes = noteSeq.map((n) => Number(n[1])).filter((v) => Number.isFinite(v)).sort((a, b) => a - b);
    const uniformD = interpValues3(uniformTimes, allCorners, DAll);
    if (noteTimes.length) {
      for (let i = 0; i < uniformTimes.length; i += 1) {
        const t = uniformTimes[i];
        const idx = bisectLeft3(noteTimes, t);
        const after = idx < noteTimes.length ? Math.abs(noteTimes[idx] - t) : Number.POSITIVE_INFINITY;
        const before = idx > 0 ? Math.abs(noteTimes[idx - 1] - t) : Number.POSITIVE_INFINITY;
        const dist = Math.min(after, before);
        if (dist > BREAK_ZERO_THRESHOLD_MS3) {
          uniformD[i] = 0;
        }
      }
    }
    const sigmaSamples = SMOOTH_SIGMA_MS3 / GRAPH_RESAMPLE_INTERVAL_MS3;
    const smoothed = gaussianFilter1d3(uniformD, sigmaSamples);
    if (noteTimes.length) {
      for (let i = 0; i < uniformTimes.length; i += 1) {
        const t = uniformTimes[i];
        const idx = bisectLeft3(noteTimes, t);
        const after = idx < noteTimes.length ? Math.abs(noteTimes[idx] - t) : Number.POSITIVE_INFINITY;
        const before = idx > 0 ? Math.abs(noteTimes[idx - 1] - t) : Number.POSITIVE_INFINITY;
        const dist = Math.min(after, before);
        if (dist > BREAK_ZERO_THRESHOLD_MS3) {
          smoothed[i] = 0;
        }
      }
    }
    return Array.from(interpValues3(allCorners, uniformTimes, smoothed));
  }
  var MIN_LN_PERCENTAGE2 = 20;
  var MIN_LN_DENSITY2 = MIN_LN_PERCENTAGE2 * 0.01;
  var TYPELN_MIN_LN_DENSITY2 = 100 * 0.01;
  function parseTimingsAndDetectSV2(osuText) {
    const lines = osuText.split("\n");
    let inTiming = false;
    const uninherited = [];
    let svTotalMs = 0;
    let svIntervals = 0;
    let inSV = false;
    let svStartTime = 0;
    const SV_EPS = 0.05;
    for (const line of lines) {
      const t = line.trim();
      if (t === "[TimingPoints]") {
        inTiming = true;
        continue;
      }
      if (inTiming && t.startsWith("[")) break;
      if (!inTiming || t.startsWith("//") || t === "") continue;
      const parts = t.split(",");
      const offset = parseFloat(parts[0]);
      const beatLength = parseFloat(parts[1]);
      const signature = parseInt(parts[2]) || 4;
      if (beatLength > 0) {
        uninherited.push({ offset, beatLength, signature });
      } else {
        const vel = -100 / beatLength;
        const isNonOne = Math.abs(vel - 1) > SV_EPS;
        if (isNonOne && !inSV) {
          svIntervals++;
          inSV = true;
          svStartTime = offset;
        } else if (!isNonOne && inSV) {
          svTotalMs += offset - svStartTime;
          inSV = false;
        }
      }
    }
    if (inSV) svTotalMs += (uninherited.length > 0 ? uninherited[uninherited.length - 1].offset : 0) - svStartTime;
    const timings = uninherited.length > 0 ? uninherited : [{ offset: 0, beatLength: 500, signature: 4 }];
    const isSV = svIntervals > 1 && svTotalMs > 2e3;
    return { timings, isSV };
  }
  function getUnitLength2(timings, timeMs) {
    let active = timings[0];
    for (const tp of timings) {
      if (tp.offset <= timeMs) active = tp;
      else break;
    }
    return active.signature * active.beatLength * 4;
  }
  function computeLNDuration2(p, timeStart, timeEnd, noteStartIdx, noteEndIdx) {
    let merged = 0;
    let curStart = -1e300, curEnd = -1e300;
    for (let k = noteStartIdx; k <= noteEndIdx; k++) {
      if (p.noteStarts[k] >= timeEnd) break;
      if ((p.noteTypes[k] & 128) !== 0) {
        if (curStart !== -1e300 && p.noteStarts[k] > curEnd) {
          merged += curEnd - curStart;
          curStart = -1e300;
          curEnd = -1e300;
        }
        if (curStart === -1e300) {
          curStart = p.noteStarts[k];
          curEnd = p.noteEnds[k];
        } else {
          curEnd = Math.max(curEnd, p.noteEnds[k]);
        }
      }
    }
    if (curStart !== -1e300) merged += curEnd - curStart;
    return merged;
  }
  function getLNParts2(pureLN, osuText, _speedRate, odFlag, cvtFlag, parsed = null) {
    const MinLNDensity = pureLN ? TYPELN_MIN_LN_DENSITY2 : MIN_LN_DENSITY2;
    const needsConvert = Boolean(cvtFlag) && (String(cvtFlag).includes("IN") || String(cvtFlag).includes("HO"));
    const pObj = parsed ? needsConvert ? cloneOsuParser3(parsed) : parsed : (() => {
      const p2 = new OsuFileParser2(osuText);
      p2.process();
      return p2;
    })();
    let p = pObj.getParsedData();
    let lnRatio;
    if (cvtFlag) {
      if (String(cvtFlag).includes("IN")) {
        try {
          pObj.modIN();
        } catch {
        }
      }
      if (String(cvtFlag).includes("HO")) {
        try {
          pObj.modHO();
        } catch {
        }
      }
    }
    if (!parsed) {
      pObj.noteTimes = pObj.getNoteTimes();
      pObj.objectIntervals = pObj.getObjectIntervals();
    }
    p = pObj.getParsedData();
    lnRatio = pObj.getLNRatio();
    const columnCount2 = pObj.getColumnCount();
    if (p.status === "Fail" || p.status === "NotMania" || lnRatio <= 0) return new Array();
    const speedRate = _speedRate !== 0 ? _speedRate : 1;
    const { timings: tpTimings, isSV } = parseTimingsAndDetectSV2(osuText);
    const SV_FIXED_BLOCK = 5e3;
    function getBlockLength(timeMs) {
      if (isSV) return SV_FIXED_BLOCK * speedRate;
      return getUnitLength2(tpTimings, timeMs) * speedRate;
    }
    function isLNPercentageValid(riceCount, LNCount, MinLnDensity) {
      if (riceCount + LNCount === 0) return false;
      return LNCount / (riceCount + LNCount) >= MinLnDensity;
    }
    function isLNDurationValid(noteStartIdx, noteEndIdx, blockStart2, blockEnd, threshold) {
      if (noteStartIdx === -1) return false;
      const duration = computeLNDuration2(p, blockStart2, blockEnd, noteStartIdx, noteEndIdx);
      return duration / (blockEnd - blockStart2) > threshold;
    }
    function countNotesInRange(timeStart, timeEnd, startIndex) {
      let rc = 0, ln = 0;
      let noteStartIdx = -1, noteEndIdx = -1;
      let idx = startIndex;
      while (idx < p.columns.length && p.noteStarts[idx] < timeEnd) {
        if (p.noteStarts[idx] >= timeStart) {
          if ((p.noteTypes[idx] & 128) === 0) rc++;
          else ln++;
          if (noteStartIdx === -1) noteStartIdx = idx;
          noteEndIdx = idx;
        }
        idx++;
      }
      return { riceCount: rc, lnCount: ln, noteStartIdx, noteEndIdx, nextIndex: idx };
    }
    const firstNoteTime = p.noteStarts[0];
    const lastNoteTime = p.noteStarts[p.columns.length - 1];
    let blockStart = firstNoteTime;
    let WindowList1 = new Array();
    let scanIndex = 0;
    while (blockStart <= lastNoteTime) {
      const blockLen = getBlockLength(blockStart);
      const blockEnd = blockStart + blockLen;
      const block = countNotesInRange(blockStart, blockEnd, scanIndex);
      scanIndex = block.nextIndex;
      if (block.noteStartIdx === -1) {
        blockStart = blockEnd;
        continue;
      }
      if (isLNPercentageValid(block.riceCount, block.lnCount, MinLNDensity)) {
        let extendEnd = blockEnd;
        let extendNoteEnd = block.noteEndIdx;
        let accumRC = block.riceCount;
        let accumLN = block.lnCount;
        while (true) {
          const nextStart = extendEnd;
          const nextEnd = nextStart + getBlockLength(nextStart);
          const peek = countNotesInRange(nextStart, nextEnd, scanIndex);
          if (peek.noteStartIdx === -1) break;
          if (!isLNDurationValid(peek.noteStartIdx, peek.noteEndIdx, nextStart, nextEnd, 0.25)) break;
          if (!isLNPercentageValid(accumRC + peek.riceCount, accumLN + peek.lnCount, MinLNDensity)) break;
          extendEnd = nextEnd;
          extendNoteEnd = peek.noteEndIdx;
          accumRC += peek.riceCount;
          accumLN += peek.lnCount;
          scanIndex = peek.nextIndex;
        }
        WindowList1.push([block.noteStartIdx, extendNoteEnd]);
        blockStart = extendEnd;
      } else {
        const nextStart = blockEnd;
        const nextEnd = nextStart + getBlockLength(nextStart);
        const peek = countNotesInRange(nextStart, nextEnd, scanIndex);
        if (peek.noteStartIdx !== -1 && !pureLN && isLNDurationValid(peek.noteStartIdx, peek.noteEndIdx, nextStart, nextEnd, 0.25)) {
          WindowList1.push([block.noteStartIdx, peek.noteEndIdx]);
          scanIndex = peek.nextIndex;
          blockStart = nextEnd;
        } else {
          scanIndex = peek.nextIndex;
          blockStart = nextEnd;
        }
      }
    }
    if (WindowList1.length === 0) return WindowList1;
    let WindowList2 = new Array();
    let windowStartIndex = -1;
    let windowEndIndex = -1;
    for (let i = 0; i < WindowList1.length; i++) {
      if (windowStartIndex !== -1) {
        if (WindowList1[i][0] <= windowEndIndex + 1) {
          windowEndIndex = WindowList1[i][1];
        } else {
          WindowList2.push([windowStartIndex, windowEndIndex]);
          windowStartIndex = -1;
        }
      }
      if (windowStartIndex === -1) {
        windowStartIndex = WindowList1[i][0];
        windowEndIndex = WindowList1[i][1];
      }
      if (i + 1 >= WindowList1.length && windowStartIndex !== -1) {
        WindowList2.push([windowStartIndex, windowEndIndex]);
      }
    }
    WindowList1 = null;
    return WindowList2;
  }
  function getCuttedNoteSeq2(noteSeq_Temp) {
    const LNTimes = [];
    let currentTime = void 0;
    let LNStartTime = -1e300;
    let LNEndTime = -1e300;
    let LNRangeList = new Array();
    for (const [, start, end] of noteSeq_Temp) {
      if (start !== currentTime) {
        if (LNStartTime !== -1e300 && LNEndTime < start) {
          LNRangeList.push([LNStartTime, LNEndTime]);
          LNStartTime = -1e300;
          LNEndTime = -1e300;
        }
        currentTime = start;
      }
      if (end !== -1) {
        if (LNStartTime === -1e300) LNStartTime = start;
        LNEndTime = Math.max(LNEndTime, end);
      }
    }
    if (LNStartTime !== -1e300) LNRangeList.push([LNStartTime, LNEndTime]);
    if (LNRangeList.length <= 0) return [];
    let i = 0;
    const noteSeq = [];
    for (const [k, start, end] of noteSeq_Temp) {
      if (start > LNRangeList[i][1]) i++;
      if (i >= LNRangeList.length) break;
      if (start >= LNRangeList[i][0]) noteSeq.push([k, start, end]);
    }
    return noteSeq;
  }
  function calculateLN2(osuText, speedRate = 1, odFlag = null, cvtFlag = null, options = {}, parsed = null) {
    const withGraph = options?.withGraph === true;
    const enableAnalyzeLN = options?.enableAnalyzeLN === true;
    const {
      status,
      x,
      K,
      T,
      noteSeq,
      noteSeqByColumn,
      lnSeq,
      tailSeq,
      lnRatio,
      columnCount: columnCount2,
      typePercentageData,
      lnPartsRatio
    } = preprocessFile4(osuText, speedRate, odFlag, cvtFlag, enableAnalyzeLN, parsed);
    if (status === "Fail") return -1;
    if (status === "NotMania") return -2;
    if (status === "NoLN") return { NoLN: true, typePercentageData };
    if (!noteSeq.length || K <= 0) return -1;
    const { allCorners, baseCorners, ACorners } = getCorners4(T, noteSeq);
    const keyUsage = getKeyUsage4(K, T, noteSeq, baseCorners);
    const activeColumns = baseCorners.map((_, i) => {
      const active = [];
      for (let k = 0; k < K; k += 1) {
        if (keyUsage[k][i]) active.push(k);
      }
      return active;
    });
    const keyUsage400 = getKeyUsage4005(K, T, noteSeq, baseCorners);
    const anchor = computeAnchor4(K, keyUsage400, baseCorners);
    const { deltaKs, Jbar: JbarBase } = computeJbar5(K, x, noteSeqByColumn, baseCorners);
    const Jbar = interpValues3(allCorners, baseCorners, JbarBase);
    const XbarBase = computeXbar4(K, x, noteSeqByColumn, activeColumns, baseCorners);
    const Xbar = interpValues3(allCorners, baseCorners, XbarBase);
    const lnRep = lnBodiesCountSparseRepresentation3(lnSeq, T);
    const PbarBase = computePbar5(x, noteSeq, lnRep, anchor, baseCorners);
    const Pbar = interpValues3(allCorners, baseCorners, PbarBase);
    const AbarBase = computeAbar4(K, activeColumns, deltaKs, ACorners, baseCorners);
    const Abar = interpValues3(allCorners, ACorners, AbarBase);
    const RbarBase = computeRbar3(K, x, noteSeqByColumn, tailSeq, baseCorners);
    const Rbar = interpValues3(allCorners, baseCorners, RbarBase);
    const { CStep, KsStep } = computeCAndKs5(K, noteSeq, keyUsage, baseCorners);
    const CArr = stepInterp5(allCorners, baseCorners, CStep);
    const KsArr = stepInterp5(allCorners, baseCorners, KsStep);
    const DAll = new Array(allCorners.length).fill(0);
    for (let i = 0; i < allCorners.length; i += 1) {
      const leftPart = 0.4 * (Abar[i] ** (3 / KsArr[i]) * Math.min(Jbar[i], 8 + 0.85 * Jbar[i])) ** 1.5;
      const rightPart = 0.6 * (Abar[i] ** (2 / 3) * (0.8 * Pbar[i] + Rbar[i] * 35 / (CArr[i] + 8))) ** 1.5;
      const SAll = (leftPart + rightPart) ** (2 / 3);
      const TAll = Abar[i] ** (3 / KsArr[i]) * Xbar[i] / (Xbar[i] + SAll + 1);
      DAll[i] = 2.7 * SAll ** 0.5 * TAll ** 1.5 + SAll * 0.27;
    }
    const gaps = new Array(allCorners.length).fill(0);
    gaps[0] = (allCorners[1] - allCorners[0]) / 2;
    gaps[gaps.length - 1] = (allCorners[allCorners.length - 1] - allCorners[allCorners.length - 2]) / 2;
    for (let i = 1; i < allCorners.length - 1; i += 1) {
      gaps[i] = (allCorners[i + 1] - allCorners[i - 1]) / 2;
    }
    const effectiveWeights = CArr.map((c, i) => c * gaps[i]);
    const sortedIndices = DAll.map((_, i) => i).sort((a, b) => DAll[a] - DAll[b]);
    const DSorted = sortedIndices.map((i) => DAll[i]);
    const wSorted = sortedIndices.map((i) => effectiveWeights[i]);
    const cumWeights = new Array(wSorted.length).fill(0);
    let running = 0;
    for (let i = 0; i < wSorted.length; i += 1) {
      running += wSorted[i];
      cumWeights[i] = running;
    }
    const totalWeight = cumWeights[cumWeights.length - 1];
    const normCumWeights = cumWeights.map((w) => w / totalWeight);
    const targetPercentiles3 = [0.945, 0.935, 0.925, 0.915, 0.845, 0.835, 0.825, 0.815];
    const percentileIndices = targetPercentiles3.map((p) => bisectLeft3(normCumWeights, p));
    const firstGroup = percentileIndices.slice(0, 4).map((idx) => DSorted[Math.min(idx, DSorted.length - 1)]);
    const secondGroup = percentileIndices.slice(4, 8).map((idx) => DSorted[Math.min(idx, DSorted.length - 1)]);
    const percentile93 = firstGroup.reduce((acc, v) => acc + v, 0) / firstGroup.length;
    const percentile83 = secondGroup.reduce((acc, v) => acc + v, 0) / secondGroup.length;
    let num = 0;
    let den = 0;
    for (let i = 0; i < DSorted.length; i += 1) {
      num += DSorted[i] ** 5 * wSorted[i];
      den += wSorted[i];
    }
    const weightedMean = (num / den) ** (1 / 5);
    let sr = 0.88 * percentile93 * 0.25 + 0.94 * percentile83 * 0.2 + weightedMean * 0.55;
    sr = sr ** 1 / 8 ** 1 * 8;
    let lnLengthTerm = 0;
    for (const [, h, t] of lnSeq) {
      lnLengthTerm += Math.min(t - h, 1e3) / 200;
    }
    const totalNotes = noteSeq.length + 0.5 * lnLengthTerm;
    const overrideLengthFactor = Number(options?.lengthFactorOverride);
    const lengthFactor = Number.isFinite(overrideLengthFactor) && overrideLengthFactor > 0 ? overrideLengthFactor : totalNotes / (totalNotes + 60);
    sr *= lengthFactor;
    sr = rescaleHigh3(sr);
    sr *= 0.975;
    const ret = {
      star: sr,
      lnRatio,
      columnCount: columnCount2,
      totalNotes,
      typePercentageData,
      lnPartsRatio
    };
    if (withGraph) {
      const DPre = applyProximityEnvelope3(allCorners, DAll, noteSeq);
      const DGraph = smoothDForGraph3(allCorners, DPre, noteSeq);
      ret.graph = {
        times: Array.from(allCorners),
        values: DGraph
      };
    }
    return ret;
  }

  // engine/livedan/js/app/config.js
  var RAW_HOST = typeof location !== "undefined" && location.host ? location.host : "";
  var IS_TOSU_SCHEME = typeof location !== "undefined" && (location.protocol === "tosu:" || RAW_HOST === "server");
  var PAGE_HOST = RAW_HOST && !IS_TOSU_SCHEME ? RAW_HOST : "localhost:24050";
  var SECURE = typeof location !== "undefined" && location.protocol === "https:";
  var APP = {
    // tosu 服务地址：页面本身由 tosu 托管，用同源 host 最稳。
    host: PAGE_HOST,
    httpOrigin: `${SECURE ? "https" : "http"}://${PAGE_HOST}`,
    wsOrigin: `${SECURE ? "wss" : "ws"}://${PAGE_HOST}`,
    wsPath: "/websocket/v2",
    // 当前段位显示窗口（单位 ms）：默认 [当前−2s, 当前+1s]。
    // 只用于「分段计算失败」时的兜底路径（computeSectionAt）。
    // 注意这条兜底路径的窗口含 1s 未来，本身就会让显示偏早；正常走分段时用不到。
    windowMs: 3e3,
    futureMs: 1e3,
    // 播放位置补偿（ms）：正数 = 把“当前时间”往后推（显示更提前），负数 = 延后。
    // 只影响显示时机，不改谱面分析/取样窗口。
    //
    // 历史：这里曾经是 -750，用来压掉「显示偏早半秒到一秒」。
    // 那个偏早的根因是难度曲线用了居中窗口（t±1s），把未来 1 秒的音符算进了当前难度
    // —— 现在曲线改成只往回看（segmentCurveLookaheadMs=0），根因已经消掉，
    // 所以这里回到 0。如果仍有轻微偏差再微调，不要一上来就填几百毫秒。
    timeOffsetMs: 0,
    // 时间轴/查找精度。
    stepMs: 1e3,
    // 背景预计算：每个 tick 最多算多久（ms）与间隔（ms），避免卡主线程。
    prefillBudgetMs: 6,
    prefillDelayMs: 16,
    // 预计算期间时间轴画布的重绘节流（ms）。
    timelinePaintIntervalMs: 180,
    // ⚠️ 已废弃，不要再读它 —— 保留只为兼容旧配置文件，代码里没有任何地方使用。
    //
    // 以前它是「4K 的 LN 显示门槛」，而 4K 区间表首档是 4.832，两者差 0.008，
    // 导致整图用 4.84、段级用表里的 4.832，同一张谱两个门槛。
    // 现在门槛只有一个来源：dan.js 的 lnFloorStar(keys)（直接读区间表首档），
    // 4K=4.832 / 6K=3.530 / 7K=4.836，整图和段级共用。
    showLnMinStar: 4.84,
    // 谱面文件抓取重试。
    fetchRetries: 6,
    fetchRetryDelayMs: 120,
    // 超过这么久没收到 tosu 消息，就停止外推播放位置（防止断流时游标一直滑）。
    staleMs: 3500,
    // 连续多少条没有谱面身份才真正清空（防 partial 包抖动）。
    missingIdentityLimit: 3,
    // true = 不显示 "Intro 1/2/3" 段位（低于 Reform 1 的段落显示 "—"）；
    // false = 保留 Intro 1-3。
    hideIntro: true,
    // true = 只在游戏进行中显示（选歌/结算/菜单隐藏）；false = 任何时候都显示。
    // 也可以在 tosu 面板的计数器设置里改（settings.json 会覆盖这里）。
    showOnlyInGame: true,
    // true = 选歌界面也显示（显示整图难度）；false = 选歌时也隐藏。
    showInSongSelect: true,
    // 本计数器在 static 下的路径（tosu 面板改设置时用于读取自己的设置）。
    counterPath: "/ManiaLiveDan.by.MiraiFx/",
    // true = 在徽章右上角额外显示 -- / - / + / ++ 角标（徽章图本身已随分档变化）。
    showTierMark: false,
    // 界面语言："en"（默认）/ "zh"。也可以在 tosu 面板的计数器设置里改
    // （settings.json 的 language 会覆盖这里）。
    language: "en",
    // true = 使用扩展段位表（4K/7K 的高难扩展区间）。
    extendedRange: false,
    // ---- 整图算法（面板下拉的默认值；三个键数各自独立）----
    // 可用范围：4K = Sunny/Daniel/Azusa/Roxy/Mixed/Companella
    //           6K/7K = Sunny/Daniel/Mixed（Azusa/Roxy 源码里只支持 4K）
    defaultAlgorithm: "Mixed",
    estimatorTimeoutMs: 6e4,
    etternaVersion: "0.72.3",
    companellaEtternaVersion: "0.74.0",
    // 光环旋转基准：**线速度**（px/秒，难度系数 = 1 时）。
    // 不要改回"一圈几秒"：周期写死的话，窗口一拖大、周长变长，线速度就跟着变快。
    // 现在周期 = 周长 / (基准线速度 × 难度系数)，窗口怎么拖都是同一条速度。
    glowBaseSpeed: 114,
    // 米段在环上占的周长权重（LN 恒为 1）。
    // 2 = 米段弧长是"同段位数字的 LN"的两倍：Alpha(11)+LN7 → 22:7（22/29 与 7/29）。
    // 改回 1 就是原来的纯段位数字比（11:7 → 11/18 与 7/18）。
    glowRcShareWeight: 2,
    // ---- 自动切段（“现在这段”） ----
    // 优先用 Sunny 的逐 note 难度曲线找边界（250ms 精度，不再被小节卡住）；
    // 曲线不可用时回退到“小节网格 + 相似段合并”。
    segmentationEnabled: true,
    // 难度曲线的取样窗口（ms）：只往回看，反映“我正在打的这一段”。
    // 调大 = 更平滑、对短促起伏不敏感；调小 = 更贴瞬时手感但容易碎。
    segmentCurveWindowMs: 1200,
    // 曲线额外往后看多少（ms）。默认 0 = 完全不看未来音符（推荐）。
    // 不要轻易调大：一往后看，难度就会在真正变之前提前变化。
    segmentCurveLookaheadMs: 0,
    // 回退路径的参数：相邻小节星数差 ≤ 这个值就合并
    // LN 占比差超过这个值就不合并（0.35 = 35 个百分点）。用户举的例子是 0%→40%，
    // 所以阈值必须小于 0.40；再小会把 LN 占比正常波动的段落切碎（实测 0.25 时段数 +25%）。
    // 密度相近但 LN 占比差别大的两段必须分开，否则前半段没 LN 也会被标成高 LN。
    segmentMergeLnDelta: 0.35,
    segmentMergeDelta: 0.35,
    // 段太短就并进相邻段（ms）；graph 路径也用它作为最短段长
    segmentMinMs: 4e3,
    // 单段最长（ms），超过就不再合并（仅回退路径）
    segmentMaxMs: 32e3,
    // 0.4.0 起算法全部在本地（js/lib/estimator），不再读 ManiaMapAnalyser 目录，
    // 所以原来的 mmaAlign / mmaBaseUrl / mmaTimeoutMs 等配置已移除。
    // ---- 光晕 ----
    // 底光那一层相对主灯的宽度倍数。1 = 不要底光；2.7 = 有明显的霓虹厚度。
    // 霓虹三层：灯芯(1x) / 紧光 / 远光，相对灯芯宽度的倍数。
    glowTightScale: 2.4,
    glowHaloScale: 3.4,
    // ---- 分段（当前段位）用哪个算法 ----
    // "sunny"（默认）：Sunny 逐段计算。它是唯一有局部信息的算法 ——
    //     实测 corr(分段星数, 音符/秒) = 0.92。
    // "mixed"：每段切片后跑 MMA 的 Mixed 管线。实测不可用，仅供验证：
    //     corr(分段值, 音符数) = 0.88、corr(, 段时长) = 0.74，36% 的段直接卡在
    //     Companella 的输出下限；同一位置把窗口从 5s 拉到 160s，数值从 3.7 单调
    //     爬到 14.4（=整图值），跟切片位置几乎无关。也就是说它量的是长度不是难度。
    //     证据脚本：tests/mma_segment_probe.mjs、tests/mma_window_sweep.mjs
    segmentEstimator: "sunny"
  };

  // engine/livedan/js/lib/estimator/intervals/4k-rc.js
  var rc4K2 = [
    [1.502, 1.631, "Intro 1 low"],
    [1.631, 1.76, "Intro 1 mid/low"],
    [1.76, 1.89, "Intro 1 mid"],
    [1.89, 2.019, "Intro 1 mid/high"],
    [2.019, 2.148, "Intro 1 high"],
    [2.148, 2.278, "Intro 2 low"],
    [2.278, 2.407, "Intro 2 mid/low"],
    [2.407, 2.502, "Intro 2 mid"],
    [2.502, 2.56, "Intro 2 mid/high"],
    [2.56, 2.619, "Intro 2 high"],
    [2.619, 2.679, "Intro 3 low"],
    [2.679, 2.737, "Intro 3 mid/low"],
    [2.737, 2.821, "Intro 3 mid"],
    [2.821, 2.929, "Intro 3 mid/high"],
    [2.929, 3.037, "Intro 3 high"],
    [3.037, 3.145, "Reform 1 low"],
    [3.145, 3.253, "Reform 1 mid/low"],
    [3.253, 3.346, "Reform 1 mid"],
    [3.346, 3.424, "Reform 1 mid/high"],
    [3.424, 3.503, "Reform 1 high"],
    [3.503, 3.581, "Reform 2 low"],
    [3.581, 3.659, "Reform 2 mid/low"],
    [3.659, 3.701, "Reform 2 mid"],
    [3.701, 3.708, "Reform 2 mid/high"],
    [3.708, 3.714, "Reform 2 high"],
    [3.714, 3.72, "Reform 3 low"],
    [3.72, 3.727, "Reform 3 mid/low"],
    [3.727, 3.81, "Reform 3 mid"],
    [3.81, 3.97, "Reform 3 mid/high"],
    [3.97, 4.13, "Reform 3 high"],
    [4.13, 4.29, "Reform 4 low"],
    [4.29, 4.45, "Reform 4 mid/low"],
    [4.45, 4.569, "Reform 4 mid"],
    [4.569, 4.648, "Reform 4 mid/high"],
    [4.648, 4.726, "Reform 4 high"],
    [4.726, 4.804, "Reform 5 low"],
    [4.804, 4.883, "Reform 5 mid/low"],
    [4.883, 4.972, "Reform 5 mid"],
    [4.972, 5.072, "Reform 5 mid/high"],
    [5.072, 5.173, "Reform 5 high"],
    [5.173, 5.273, "Reform 6 low"],
    [5.273, 5.373, "Reform 6 mid/low"],
    [5.373, 5.441, "Reform 6 mid"],
    [5.441, 5.476, "Reform 6 mid/high"],
    [5.476, 5.511, "Reform 6 high"],
    [5.511, 5.547, "Reform 7 low"],
    [5.547, 5.582, "Reform 7 mid/low"],
    [5.582, 5.646, "Reform 7 mid"],
    [5.646, 5.738, "Reform 7 mid/high"],
    [5.738, 5.829, "Reform 7 high"],
    [5.829, 5.921, "Reform 8 low"],
    [5.921, 6.013, "Reform 8 mid/low"],
    [6.013, 6.069, "Reform 8 mid"],
    [6.069, 6.09, "Reform 8 mid/high"],
    [6.09, 6.11, "Reform 8 high"],
    [6.11, 6.13, "Reform 9 low"],
    [6.13, 6.151, "Reform 9 mid/low"],
    [6.151, 6.205, "Reform 9 mid"],
    [6.205, 6.294, "Reform 9 mid/high"],
    [6.294, 6.382, "Reform 9 high"],
    [6.382, 6.471, "Reform 10 low"],
    [6.471, 6.56, "Reform 10 mid/low"],
    [6.56, 6.616, "Reform 10 mid"],
    [6.616, 6.641, "Reform 10 mid/high"],
    [6.641, 6.666, "Reform 10 high"],
    [6.666, 6.691, "Alpha low"],
    [6.691, 6.716, "Alpha mid/low"],
    [6.716, 6.773, "Alpha mid"],
    [6.773, 6.86, "Alpha mid/high"],
    [6.86, 6.947, "Alpha high"],
    [6.947, 7.034, "Beta low"],
    [7.034, 7.121, "Beta mid/low"],
    [7.121, 7.214, "Beta mid"],
    [7.214, 7.312, "Beta mid/high"],
    [7.312, 7.41, "Beta high"],
    [7.41, 7.509, "Gamma low"],
    [7.509, 7.607, "Gamma mid/low"],
    [7.607, 7.705, "Gamma mid"],
    [7.705, 7.803, "Gamma mid/high"],
    [7.803, 7.901, "Gamma high"],
    [7.901, 8, "Delta low"],
    [8, 8.098, "Delta mid/low"],
    [8.098, 8.244, "Delta mid"],
    [8.244, 8.438, "Delta mid/high"],
    [8.438, 8.631, "Delta high"],
    [8.631, 8.825, "Epsilon low"],
    [8.825, 9.019, "Epsilon mid/low"],
    [9.019, 9.172, "Epsilon mid"],
    [9.172, 9.285, "Epsilon mid/high"],
    [9.285, 9.398, "Epsilon high"],
    [9.398, 9.511, "Emik Zeta low"],
    [9.511, 9.624, "Emik Zeta mid/low"],
    [9.624, 9.742, "Emik Zeta mid"],
    [9.742, 9.867, "Emik Zeta mid/high"],
    [9.867, 9.991, "Emik Zeta high"],
    [9.991, 10.116, "Thaumiel Eta low"],
    [10.116, 10.241, "Thaumiel Eta mid/low"],
    [10.241, 10.358, "Thaumiel Eta mid"],
    [10.358, 10.468, "Thaumiel Eta mid/high"],
    [10.468, 10.578, "Thaumiel Eta high"],
    [10.578, 10.689, "CloverWisp Theta low"],
    [10.689, 10.799, "CloverWisp Theta mid/low"],
    [10.799, 10.909, "CloverWisp Theta mid"],
    [10.909, 11.019, "CloverWisp Theta mid/high"],
    [11.019, 11.129, "CloverWisp Theta high"]
  ];

  // engine/livedan/js/lib/estimator/intervals/4k-rc-ext.js
  var rcExt4K2 = [
    [1.502, 1.631, "Intro 1 low"],
    [1.631, 1.76, "Intro 1 mid/low"],
    [1.76, 1.89, "Intro 1 mid"],
    [1.89, 2.019, "Intro 1 mid/high"],
    [2.019, 2.148, "Intro 1 high"],
    [2.148, 2.278, "Intro 2 low"],
    [2.278, 2.407, "Intro 2 mid/low"],
    [2.407, 2.502, "Intro 2 mid"],
    [2.502, 2.56, "Intro 2 mid/high"],
    [2.56, 2.619, "Intro 2 high"],
    [2.619, 2.679, "Intro 3 low"],
    [2.679, 2.737, "Intro 3 mid/low"],
    [2.737, 2.821, "Intro 3 mid"],
    [2.821, 2.929, "Intro 3 mid/high"],
    [2.929, 3.037, "Intro 3 high"],
    [3.037, 3.145, "Reform 1 low"],
    [3.145, 3.253, "Reform 1 mid/low"],
    [3.253, 3.346, "Reform 1 mid"],
    [3.346, 3.424, "Reform 1 mid/high"],
    [3.424, 3.503, "Reform 1 high"],
    [3.503, 3.581, "Reform 2 low"],
    [3.581, 3.659, "Reform 2 mid/low"],
    [3.659, 3.701, "Reform 2 mid"],
    [3.701, 3.708, "Reform 2 mid/high"],
    [3.708, 3.714, "Reform 2 high"],
    [3.714, 3.72, "Reform 3 low"],
    [3.72, 3.727, "Reform 3 mid/low"],
    [3.727, 3.81, "Reform 3 mid"],
    [3.81, 3.97, "Reform 3 mid/high"],
    [3.97, 4.13, "Reform 3 high"],
    [4.13, 4.29, "Reform 4 low"],
    [4.29, 4.45, "Reform 4 mid/low"],
    [4.45, 4.569, "Reform 4 mid"],
    [4.569, 4.648, "Reform 4 mid/high"],
    [4.648, 4.726, "Reform 4 high"],
    [4.726, 4.804, "Reform 5 low"],
    [4.804, 4.883, "Reform 5 mid/low"],
    [4.883, 4.972, "Reform 5 mid"],
    [4.972, 5.072, "Reform 5 mid/high"],
    [5.072, 5.173, "Reform 5 high"],
    [5.173, 5.273, "Reform 6 low"],
    [5.273, 5.373, "Reform 6 mid/low"],
    [5.373, 5.441, "Reform 6 mid"],
    [5.441, 5.476, "Reform 6 mid/high"],
    [5.476, 5.511, "Reform 6 high"],
    [5.511, 5.547, "Reform 7 low"],
    [5.547, 5.582, "Reform 7 mid/low"],
    [5.582, 5.646, "Reform 7 mid"],
    [5.646, 5.738, "Reform 7 mid/high"],
    [5.738, 5.829, "Reform 7 high"],
    [5.829, 5.921, "Reform 8 low"],
    [5.921, 6.013, "Reform 8 mid/low"],
    [6.013, 6.069, "Reform 8 mid"],
    [6.069, 6.09, "Reform 8 mid/high"],
    [6.09, 6.11, "Reform 8 high"],
    [6.11, 6.13, "Reform 9 low"],
    [6.13, 6.151, "Reform 9 mid/low"],
    [6.151, 6.205, "Reform 9 mid"],
    [6.205, 6.294, "Reform 9 mid/high"],
    [6.294, 6.382, "Reform 9 high"],
    [6.382, 6.471, "Reform 10 low"],
    [6.471, 6.56, "Reform 10 mid/low"],
    [6.56, 6.616, "Reform 10 mid"],
    [6.616, 6.641, "Reform 10 mid/high"],
    [6.641, 6.666, "Reform 10 high"],
    [6.666, 6.691, "Alpha low"],
    [6.691, 6.716, "Alpha mid/low"],
    [6.716, 6.773, "Alpha mid"],
    [6.773, 6.86, "Alpha mid/high"],
    [6.86, 6.947, "Alpha high"],
    [6.947, 7.034, "Beta low"],
    [7.034, 7.121, "Beta mid/low"],
    [7.121, 7.214, "Beta mid"],
    [7.214, 7.312, "Beta mid/high"],
    [7.312, 7.41, "Beta high"],
    [7.41, 7.509, "Gamma low"],
    [7.509, 7.607, "Gamma mid/low"],
    [7.607, 7.705, "Gamma mid"],
    [7.705, 7.803, "Gamma mid/high"],
    [7.803, 7.901, "Gamma high"],
    [7.901, 8, "Delta low"],
    [8, 8.098, "Delta mid/low"],
    [8.098, 8.244, "Delta mid"],
    [8.244, 8.438, "Delta mid/high"],
    [8.438, 8.631, "Delta high"],
    [8.631, 8.825, "Epsilon low"],
    [8.825, 9.019, "Epsilon mid/low"],
    [9.019, 9.172, "Epsilon mid"],
    [9.172, 9.285, "Epsilon mid/high"],
    [9.285, 9.398, "Epsilon high"],
    [9.398, 9.511, "Emik Zeta low"],
    [9.511, 9.624, "Emik Zeta mid/low"],
    [9.624, 9.742, "Emik Zeta mid"],
    [9.742, 9.867, "Emik Zeta mid/high"],
    [9.867, 9.991, "Emik Zeta high"],
    [9.991, 10.116, "Thaumiel Eta low"],
    [10.116, 10.241, "Thaumiel Eta mid/low"],
    [10.241, 10.358, "Thaumiel Eta mid"],
    [10.358, 10.468, "Thaumiel Eta mid/high"],
    [10.468, 10.578, "Thaumiel Eta high"],
    [10.578, 10.689, "CloverWisp Theta low"],
    [10.689, 10.799, "CloverWisp Theta mid/low"],
    [10.799, 10.909, "CloverWisp Theta mid"],
    [10.909, 11.019, "CloverWisp Theta mid/high"],
    [11.019, 11.129, "CloverWisp Theta high"],
    [11.129, 11.544, "Iota low"],
    [11.544, 11.7373, "Iota mid/low"],
    [11.7373, 11.919, "Iota mid"],
    [11.919, 12.0888, "Iota mid/high"],
    [12.0888, 12.2586, "Iota high"],
    [12.2586, 12.4285, "Kappa low"],
    [12.4285, 12.5983, "Kappa mid/low"],
    [12.5983, 12.7319, "Kappa mid"],
    [12.7319, 12.8291, "Kappa mid/high"],
    [12.8291, 12.9264, "Kappa high"],
    [12.9264, 13.0236, "Lambda low"],
    [13.0236, 13.1209, "Lambda mid/low"],
    [13.1209, 13.2368, "Lambda mid"],
    [13.2368, 13.3715, "Lambda mid/high"],
    [13.3715, 13.5061, "Lambda high"],
    [13.5061, 13.6407, "Mu low"],
    [13.6407, 13.7754, "Mu mid/low"],
    [13.7754, 13.952, "Mu mid"],
    [13.952, 14.1707, "Mu mid/high"],
    [14.1707, 14.3894, "Mu high"],
    [14.3894, 14.6081, "Nu low"],
    [14.6081, 14.8268, "Nu mid/low"],
    [14.8268, 15.1225, "Nu mid"],
    [15.1225, 15.4952, "Nu mid/high"],
    [15.4952, 15.8678, "Nu high"],
    [15.8678, 16.2405, "Xi low"],
    [16.2405, 16.6132, "Xi mid/low"],
    [16.6132, 16.837, "Xi mid"],
    [16.837, 16.9121, "Xi mid/high"],
    [16.9121, 16.9871, "Xi high"],
    [16.9871, 17.0621, "Omicron low"],
    [17.0621, 17.1371, "Omicron mid/low"],
    [17.1371, 17.5279, "Omicron mid"],
    [17.5279, 18.2344, "Omicron mid/high"],
    [18.2344, 18.941, "Omicron high"],
    [18.941, 19.6475, "Pi low"],
    [19.6475, 20.3541, "Pi mid/low"],
    [20.3541, 21.0125, "Pi mid"],
    [21.0125, 21.6229, "Pi mid/high"],
    [21.6229, 22.2332, "Pi high"],
    [22.2332, 22.8436, "Rho low"],
    [22.8436, 23.4539, "Rho mid/low"],
    [23.4539, 24.0643, "Rho mid"],
    [24.0643, 24.6747, "Rho mid/high"],
    [24.6747, 25.285, "Rho high"]
  ];

  // engine/livedan/js/lib/estimator/intervals/4k-ln.js
  var ln4K2 = [
    [4.832, 4.898, "LN 5 mid"],
    [4.898, 4.963, "LN 5 mid/high"],
    [4.963, 5.029, "LN 5 high"],
    [5.029, 5.095, "LN 6 low"],
    [5.095, 5.16, "LN 6 mid/low"],
    [5.16, 5.213, "LN 6 mid"],
    [5.213, 5.264, "LN 6 mid/high"],
    [5.264, 5.314, "LN 6 high"],
    [5.314, 5.446, "LN 7 low"],
    [5.446, 5.521, "LN 7 mid/low"],
    [5.521, 5.577, "LN 7 mid"],
    [5.577, 5.631, "LN 7 mid/high"],
    [5.631, 5.686, "LN 7 high"],
    [5.686, 5.74, "LN 8 low"],
    [5.74, 5.794, "LN 8 mid/low"],
    [5.794, 5.853, "LN 8 mid"],
    [5.853, 5.917, "LN 8 mid/high"],
    [5.917, 5.981, "LN 8 high"],
    [5.981, 6.044, "LN 9 low"],
    [6.044, 6.108, "LN 9 mid/low"],
    [6.108, 6.175, "LN 9 mid"],
    [6.175, 6.246, "LN 9 mid/high"],
    [6.246, 6.318, "LN 9 high"],
    [6.318, 6.389, "LN 10 low"],
    [6.389, 6.461, "LN 10 mid/low"],
    [6.461, 6.534, "LN 10 mid"],
    [6.534, 6.611, "LN 10 mid/high"],
    [6.611, 6.687, "LN 10 high"],
    [6.687, 6.763, "LN 11 low"],
    [6.763, 6.839, "LN 11 mid/low"],
    [6.839, 6.898, "LN 11 mid"],
    [6.898, 6.92, "LN 11 mid/high"],
    [6.92, 6.941, "LN 11 high"],
    [6.941, 7.023, "LN 12 low"],
    [7.023, 7.068, "LN 12 mid/low"],
    [7.068, 7.136, "LN 12 mid"],
    [7.136, 7.225, "LN 12 mid/high"],
    [7.225, 7.313, "LN 12 high"],
    [7.313, 7.401, "LN 13 low"],
    [7.401, 7.49, "LN 13 mid/low"],
    [7.49, 7.578, "LN 13 mid"],
    [7.578, 7.665, "LN 13 mid/high"],
    [7.665, 7.753, "LN 13 high"],
    [7.753, 7.841, "LN 14 low"],
    [7.841, 7.929, "LN 14 mid/low"],
    [7.929, 8.013, "LN 14 mid"],
    [8.013, 8.093, "LN 14 mid/high"],
    [8.093, 8.173, "LN 14 high"],
    [8.173, 8.253, "LN 15 low"],
    [8.253, 8.333, "LN 15 mid/low"],
    [8.333, 8.389, "LN 15 mid"],
    [8.389, 8.428, "LN 15 mid/high"],
    [8.428, 8.47, "LN 15 high"],
    [8.47, 8.509, "Hypersovae LN 16 low"],
    [8.509, 8.548, "Hypersovae LN 16 mid/low"],
    [8.548, 8.586, "Hypersovae LN 16 mid"],
    [8.586, 8.635, "Hypersovae LN 16 mid/high"],
    [8.635, 8.908, "Hypersovae LN 16 high"],
    [8.908, 9.044, "Lnlism LN 17 low"],
    [9.044, 9.18, "Lnlism LN 17 mid/low"],
    [9.18, 9.316, "Lnlism LN 17 mid"],
    [9.316, 9.452, "Lnlism LN 17 mid/high"],
    [9.452, 9.589, "Lnlism LN 17 high"]
  ];

  // engine/livedan/js/lib/estimator/intervals/4k-ln-ext.js
  var lnExt4K2 = [
    [4.832, 4.898, "LN 5 mid"],
    [4.898, 4.963, "LN 5 mid/high"],
    [4.963, 5.095, "LN 5 high"],
    [5.095, 5.143, "LN 6 low"],
    [5.143, 5.16, "LN 6 mid/low"],
    [5.16, 5.213, "LN 6 mid"],
    [5.213, 5.264, "LN 6 mid/high"],
    [5.264, 5.314, "LN 6 high"],
    [5.314, 5.446, "LN 7 low"],
    [5.446, 5.521, "LN 7 mid/low"],
    [5.521, 5.577, "LN 7 mid"],
    [5.577, 5.631, "LN 7 mid/high"],
    [5.631, 5.686, "LN 7 high"],
    [5.686, 5.74, "LN 8 low"],
    [5.74, 5.794, "LN 8 mid/low"],
    [5.794, 5.853, "LN 8 mid"],
    [5.853, 5.917, "LN 8 mid/high"],
    [5.917, 5.981, "LN 8 high"],
    [5.981, 6.044, "LN 9 low"],
    [6.044, 6.108, "LN 9 mid/low"],
    [6.108, 6.175, "LN 9 mid"],
    [6.175, 6.246, "LN 9 mid/high"],
    [6.246, 6.318, "LN 9 high"],
    [6.318, 6.389, "LN 10 low"],
    [6.389, 6.461, "LN 10 mid/low"],
    [6.461, 6.534, "LN 10 mid"],
    [6.534, 6.611, "LN 10 mid/high"],
    [6.611, 6.687, "LN 10 high"],
    [6.687, 6.763, "LN 11 low"],
    [6.763, 6.839, "LN 11 mid/low"],
    [6.839, 6.898, "LN 11 mid"],
    [6.898, 6.92, "LN 11 mid/high"],
    [6.92, 6.941, "LN 11 high"],
    [6.941, 7.023, "LN 12 low"],
    [7.023, 7.068, "LN 12 mid/low"],
    [7.068, 7.136, "LN 12 mid"],
    [7.136, 7.225, "LN 12 mid/high"],
    [7.225, 7.313, "LN 12 high"],
    [7.313, 7.401, "LN 13 low"],
    [7.401, 7.49, "LN 13 mid/low"],
    [7.49, 7.578, "LN 13 mid"],
    [7.578, 7.665, "LN 13 mid/high"],
    [7.665, 7.753, "LN 13 high"],
    [7.753, 7.841, "LN 14 low"],
    [7.841, 7.929, "LN 14 mid/low"],
    [7.929, 8.013, "LN 14 mid"],
    [8.013, 8.093, "LN 14 mid/high"],
    [8.093, 8.173, "LN 14 high"],
    [8.173, 8.253, "LN 15 low"],
    [8.253, 8.333, "LN 15 mid/low"],
    [8.333, 8.389, "LN 15 mid"],
    [8.389, 8.428, "LN 15 mid/high"],
    [8.428, 8.47, "LN 15 high"],
    [8.47, 8.509, "Hypersovae LN 16 low"],
    [8.509, 8.548, "Hypersovae LN 16 mid/low"],
    [8.548, 8.586, "Hypersovae LN 16 mid"],
    [8.586, 8.635, "Hypersovae LN 16 mid/high"],
    [8.635, 8.908, "Hypersovae LN 16 high"],
    [8.908, 9.044, "Lnlism LN 17 low"],
    [9.044, 9.18, "Lnlism LN 17 mid/low"],
    [9.18, 9.2059, "Lnlism LN 17 mid"],
    [9.2059, 9.2546, "Lnlism LN 17 mid/high"],
    [9.2546, 9.3034, "Lnlism LN 17 high"],
    [9.3034, 9.3522, "LN 18 low"],
    [9.3522, 9.401, "LN 18 mid/low"],
    [9.401, 9.486, "LN 18 mid"],
    [9.486, 9.6074, "LN 18 mid/high"],
    [9.6074, 9.7287, "LN 18 high"],
    [9.7287, 9.85, "LN 19 low"],
    [9.85, 9.9713, "LN 19 mid/low"],
    [9.9713, 10.0612, "LN 19 mid"],
    [10.0612, 10.1196, "LN 19 mid/high"],
    [10.1196, 10.178, "LN 19 high"],
    [10.178, 10.2364, "LN 20 low"],
    [10.2364, 10.2949, "LN 20 mid/low"],
    [10.2949, 10.3533, "LN 20 mid"],
    [10.3533, 10.4117, "LN 20 mid/high"],
    [10.4117, 10.4702, "LN 20 high"]
  ];

  // engine/livedan/js/lib/estimator/intervals/6k-rc.js
  var rc6K2 = [
    [3.43, 3.526, "Regular 0 low"],
    [3.526, 3.622, "Regular 0 mid/low"],
    [3.622, 3.718, "Regular 0 mid"],
    [3.718, 3.814, "Regular 0 mid/high"],
    [3.814, 3.91, "Regular 0 high"],
    [3.91, 4.006, "Regular 1 low"],
    [4.006, 4.102, "Regular 1 mid/low"],
    [4.102, 4.21, "Regular 1 mid"],
    [4.21, 4.33, "Regular 1 mid/high"],
    [4.33, 4.45, "Regular 1 high"],
    [4.45, 4.57, "Regular 2 low"],
    [4.57, 4.69, "Regular 2 mid/low"],
    [4.69, 4.831, "Regular 2 mid"],
    [4.831, 4.993, "Regular 2 mid/high"],
    [4.993, 5.155, "Regular 2 high"],
    [5.155, 5.317, "Regular 3 low"],
    [5.317, 5.479, "Regular 3 mid/low"],
    [5.479, 5.59, "Regular 3 mid"],
    [5.59, 5.65, "Regular 3 mid/high"],
    [5.65, 5.71, "Regular 3 high"],
    [5.71, 5.77, "Regular 4 low"],
    [5.77, 5.83, "Regular 4 mid/low"],
    [5.83, 5.919, "Regular 4 mid"],
    [5.919, 6.037, "Regular 4 mid/high"],
    [6.037, 6.155, "Regular 4 high"],
    [6.155, 6.273, "Regular 5 low"],
    [6.273, 6.391, "Regular 5 mid/low"],
    [6.391, 6.49, "Regular 5 mid"],
    [6.49, 6.57, "Regular 5 mid/high"],
    [6.57, 6.65, "Regular 5 high"],
    [6.65, 6.73, "Regular 6 low"],
    [6.73, 6.81, "Regular 6 mid/low"],
    [6.81, 6.873, "Regular 6 mid"],
    [6.873, 6.919, "Regular 6 mid/high"],
    [6.919, 6.965, "Regular 6 high"],
    [6.965, 7.011, "Regular 7 low"],
    [7.011, 7.057, "Regular 7 mid/low"],
    [7.057, 7.119, "Regular 7 mid"],
    [7.119, 7.197, "Regular 7 mid/high"],
    [7.197, 7.275, "Regular 7 high"],
    [7.275, 7.353, "Regular 8 low"],
    [7.353, 7.431, "Regular 8 mid/low"],
    [7.431, 7.503, "Regular 8 mid"],
    [7.503, 7.569, "Regular 8 mid/high"],
    [7.569, 7.635, "Regular 8 high"],
    [7.635, 7.701, "Regular 9 low"],
    [7.701, 7.767, "Regular 9 mid/low"],
    [7.767, 7.833, "Regular 9 mid"],
    [7.833, 7.899, "Regular 9 mid/high"],
    [7.899, 7.965, "Regular 9 high"],
    // ---- 以下五档为推算值（extrapolated），非官方阈值 ----
    // MMA 上游 6k-rc.js 止于 "Regular 9 high" 7.965 星；网页的 6K 阶梯还有
    // terra / celestial / mystery / nihility / finish 五档，但星数区间未公开。
    // 这里沿用上游自己的档距递减规律接上去：Regular 8 宽 0.36、Regular 9 宽 0.33，
    // 之后每档按 0.917 倍继续收窄，五档合计 7.965 → 9.246 星。
    [7.965, 8.025, "Regular Terra low"],
    [8.025, 8.086, "Regular Terra mid/low"],
    [8.086, 8.146, "Regular Terra mid"],
    [8.146, 8.207, "Regular Terra mid/high"],
    [8.207, 8.268, "Regular Terra high"],
    [8.268, 8.323, "Regular Celestial low"],
    [8.323, 8.378, "Regular Celestial mid/low"],
    [8.378, 8.434, "Regular Celestial mid"],
    [8.434, 8.489, "Regular Celestial mid/high"],
    [8.489, 8.545, "Regular Celestial high"],
    [8.545, 8.596, "Regular Mystery low"],
    [8.596, 8.646, "Regular Mystery mid/low"],
    [8.646, 8.697, "Regular Mystery mid"],
    [8.697, 8.748, "Regular Mystery mid/high"],
    [8.748, 8.799, "Regular Mystery high"],
    [8.799, 8.846, "Regular Nihility low"],
    [8.846, 8.892, "Regular Nihility mid/low"],
    [8.892, 8.939, "Regular Nihility mid"],
    [8.939, 8.985, "Regular Nihility mid/high"],
    [8.985, 9.032, "Regular Nihility high"],
    [9.032, 9.075, "Regular Finish low"],
    [9.075, 9.117, "Regular Finish mid/low"],
    [9.117, 9.16, "Regular Finish mid"],
    [9.16, 9.203, "Regular Finish mid/high"],
    [9.203, 9.246, "Regular Finish high"]
  ];

  // engine/livedan/js/lib/estimator/intervals/6k-ln.js
  var ln6K2 = [
    [3.53, 3.718, "LN 0 low"],
    [3.718, 3.906, "LN 0 mid/low"],
    [3.906, 4.094, "LN 0 mid"],
    [4.094, 4.282, "LN 0 mid/high"],
    [4.282, 4.47, "LN 0 high"],
    [4.47, 4.658, "LN 1 low"],
    [4.658, 4.846, "LN 1 mid/low"],
    [4.846, 4.974, "LN 1 mid"],
    [4.974, 5.042, "LN 1 mid/high"],
    [5.042, 5.11, "LN 1 high"],
    [5.11, 5.178, "LN 2 low"],
    [5.178, 5.246, "LN 2 mid/low"],
    [5.246, 5.294, "LN 2 mid"],
    [5.294, 5.322, "LN 2 mid/high"],
    [5.322, 5.35, "LN 2 high"],
    [5.35, 5.378, "LN 3 low"],
    [5.378, 5.406, "LN 3 mid/low"],
    [5.406, 5.513, "LN 3 mid"],
    [5.513, 5.699, "LN 3 mid/high"],
    [5.699, 5.885, "LN 3 high"],
    [5.885, 6.071, "LN 4 low"],
    [6.071, 6.257, "LN 4 mid/low"],
    [6.257, 6.323, "LN 4 mid"],
    [6.323, 6.329, "LN 4 mid/high"],
    [6.329, 6.335, "LN 4 high"],
    [6.335, 6.341, "LN 5 low"],
    [6.341, 6.347, "LN 5 mid/low"],
    [6.347, 6.371, "LN 5 mid"],
    [6.371, 6.473, "LN 5 mid/high"],
    [6.473, 6.575, "LN 5 high"],
    [6.575, 6.677, "LN 6 low"],
    [6.677, 6.779, "LN 6 mid/low"],
    [6.779, 6.84, "LN 6 mid"],
    [6.84, 6.86, "LN 6 mid/high"],
    [6.86, 6.88, "LN 6 high"],
    [6.88, 6.9, "LN 7 low"],
    [6.9, 6.92, "LN 7 mid/low"],
    [6.92, 6.973, "LN 7 mid"],
    [6.973, 7.059, "LN 7 mid/high"],
    [7.059, 7.145, "LN 7 high"],
    [7.145, 7.231, "LN 8 low"],
    [7.231, 7.317, "LN 8 mid/low"],
    [7.317, 7.366, "LN 8 mid"],
    [7.366, 7.378, "LN 8 mid/high"],
    [7.378, 7.39, "LN 8 high"],
    [7.39, 7.402, "LN 9 low"],
    [7.402, 7.414, "LN 9 mid/low"],
    [7.414, 7.469, "LN 9 mid"],
    [7.469, 7.567, "LN 9 mid/high"],
    [7.567, 7.665, "LN 9 high"],
    [7.665, 7.763, "LN Terra low"],
    [7.763, 7.861, "LN Terra mid/low"],
    [7.861, 7.952, "LN Terra mid"],
    [7.952, 8.036, "LN Terra mid/high"],
    [8.036, 8.12, "LN Terra high"],
    [8.12, 8.204, "LN Celestial low"],
    [8.204, 8.288, "LN Celestial mid/low"],
    [8.288, 8.367, "LN Celestial mid"],
    [8.367, 8.441, "LN Celestial mid/high"],
    [8.441, 8.515, "LN Celestial high"],
    [8.515, 8.589, "LN Mystery low"],
    [8.589, 8.663, "LN Mystery mid/low"],
    [8.663, 8.737, "LN Mystery mid"],
    [8.737, 8.811, "LN Mystery mid/high"],
    [8.811, 8.885, "LN Mystery high"],
    [8.885, 8.959, "LN Nihility low"],
    [8.959, 9.033, "LN Nihility mid/low"],
    [9.033, 9.112, "LN Nihility mid"],
    [9.112, 9.196, "LN Nihility mid/high"],
    [9.196, 9.28, "LN Nihility high"],
    [9.28, 9.364, "LN Finish low"],
    [9.364, 9.448, "LN Finish mid/low"],
    [9.448, 9.532, "LN Finish mid"],
    [9.532, 9.616, "LN Finish mid/high"],
    [9.616, 9.7, "LN Finish high"]
  ];

  // engine/livedan/js/lib/estimator/intervals/7k-rc.js
  var rc7K2 = [
    [3.5085, 3.6631, "Regular 0 low"],
    [3.6631, 3.8177, "Regular 0 mid/low"],
    [3.8177, 3.9723, "Regular 0 mid"],
    [3.9723, 4.1269, "Regular 0 mid/high"],
    [4.1269, 4.2815, "Regular 0 high"],
    [4.2815, 4.4361, "Regular 1 low"],
    [4.4361, 4.5907, "Regular 1 mid/low"],
    [4.5907, 4.7202, "Regular 1 mid"],
    [4.7202, 4.8246, "Regular 1 mid/high"],
    [4.8246, 4.929, "Regular 1 high"],
    [4.929, 5.0334, "Regular 2 low"],
    [5.0334, 5.1378, "Regular 2 mid/low"],
    [5.1378, 5.2379, "Regular 2 mid"],
    [5.2379, 5.3337, "Regular 2 mid/high"],
    [5.3337, 5.4295, "Regular 2 high"],
    [5.4295, 5.5253, "Regular 3 low"],
    [5.5253, 5.6211, "Regular 3 mid/low"],
    [5.6211, 5.6927, "Regular 3 mid"],
    [5.6927, 5.7401, "Regular 3 mid/high"],
    [5.7401, 5.7875, "Regular 3 high"],
    [5.7875, 5.8349, "Regular 4 low"],
    [5.8349, 5.8823, "Regular 4 mid/low"],
    [5.8823, 5.9313, "Regular 4 mid"],
    [5.9313, 5.9819, "Regular 4 mid/high"],
    [5.9819, 6.0325, "Regular 4 high"],
    [6.0325, 6.0831, "Regular 5 low"],
    [6.0831, 6.1337, "Regular 5 mid/low"],
    [6.1337, 6.2176, "Regular 5 mid"],
    [6.2176, 6.3348, "Regular 5 mid/high"],
    [6.3348, 6.452, "Regular 5 high"],
    [6.452, 6.5692, "Regular 6 low"],
    [6.5692, 6.6864, "Regular 6 mid/low"],
    [6.6864, 6.7772, "Regular 6 mid"],
    [6.7772, 6.8416, "Regular 6 mid/high"],
    [6.8416, 6.906, "Regular 6 high"],
    [6.906, 6.9704, "Regular 7 low"],
    [6.9704, 7.0348, "Regular 7 mid/low"],
    [7.0348, 7.1085, "Regular 7 mid"],
    [7.1085, 7.1915, "Regular 7 mid/high"],
    [7.1915, 7.2745, "Regular 7 high"],
    [7.2745, 7.3575, "Regular 8 low"],
    [7.3575, 7.4405, "Regular 8 mid/low"],
    [7.4405, 7.5096, "Regular 8 mid"],
    [7.5096, 7.5648, "Regular 8 mid/high"],
    [7.5648, 7.62, "Regular 8 high"],
    [7.62, 7.6752, "Regular 9 low"],
    [7.6752, 7.7304, "Regular 9 mid/low"],
    [7.7304, 7.8134, "Regular 9 mid"],
    [7.8134, 7.9242, "Regular 9 mid/high"],
    [7.9242, 8.035, "Regular 9 high"],
    [8.035, 8.1458, "Regular 10 low"],
    [8.1458, 8.2566, "Regular 10 mid/low"],
    [8.2566, 8.357, "Regular 10 mid"],
    [8.357, 8.447, "Regular 10 mid/high"],
    [8.447, 8.537, "Regular 10 high"],
    [8.537, 8.627, "Regular Gamma low"],
    [8.627, 8.717, "Regular Gamma mid/low"],
    [8.717, 8.8079, "Regular Gamma mid"],
    [8.8079, 8.8997, "Regular Gamma mid/high"],
    [8.8997, 8.9915, "Regular Gamma high"],
    [8.9915, 9.0833, "Regular Azimuth low"],
    [9.0833, 9.1751, "Regular Azimuth mid/low"],
    [9.1751, 9.2921, "Regular Azimuth mid"],
    [9.2921, 9.4343, "Regular Azimuth mid/high"],
    [9.4343, 9.5765, "Regular Azimuth high"],
    [9.5765, 9.7187, "Regular Zenith low"],
    [9.7187, 9.8609, "Regular Zenith mid/low"],
    [9.8609, 9.9728, "Regular Zenith mid"],
    [9.9728, 10.0544, "Regular Zenith mid/high"],
    [10.0544, 10.136, "Regular Zenith high"],
    [10.136, 10.2176, "Regular Stellium low"],
    [10.2176, 10.2992, "Regular Stellium mid/low"],
    [10.2992, 10.3808, "Regular Stellium mid"],
    [10.3808, 10.4624, "Regular Stellium mid/high"],
    [10.4624, 10.544, "Regular Stellium high"]
  ];

  // engine/livedan/js/lib/estimator/intervals/7k-rc-ext.js
  var rcExt7K2 = [
    [3.5085, 3.6631, "Regular 0 low"],
    [3.6631, 3.8177, "Regular 0 mid/low"],
    [3.8177, 3.9723, "Regular 0 mid"],
    [3.9723, 4.1269, "Regular 0 mid/high"],
    [4.1269, 4.2815, "Regular 0 high"],
    [4.2815, 4.4361, "Regular 1 low"],
    [4.4361, 4.5907, "Regular 1 mid/low"],
    [4.5907, 4.7202, "Regular 1 mid"],
    [4.7202, 4.8246, "Regular 1 mid/high"],
    [4.8246, 4.929, "Regular 1 high"],
    [4.929, 5.0334, "Regular 2 low"],
    [5.0334, 5.1378, "Regular 2 mid/low"],
    [5.1378, 5.2379, "Regular 2 mid"],
    [5.2379, 5.3337, "Regular 2 mid/high"],
    [5.3337, 5.4295, "Regular 2 high"],
    [5.4295, 5.5253, "Regular 3 low"],
    [5.5253, 5.6211, "Regular 3 mid/low"],
    [5.6211, 5.6927, "Regular 3 mid"],
    [5.6927, 5.7401, "Regular 3 mid/high"],
    [5.7401, 5.7875, "Regular 3 high"],
    [5.7875, 5.8349, "Regular 4 low"],
    [5.8349, 5.8823, "Regular 4 mid/low"],
    [5.8823, 5.9313, "Regular 4 mid"],
    [5.9313, 5.9819, "Regular 4 mid/high"],
    [5.9819, 6.0325, "Regular 4 high"],
    [6.0325, 6.0831, "Regular 5 low"],
    [6.0831, 6.1337, "Regular 5 mid/low"],
    [6.1337, 6.2176, "Regular 5 mid"],
    [6.2176, 6.3348, "Regular 5 mid/high"],
    [6.3348, 6.452, "Regular 5 high"],
    [6.452, 6.5692, "Regular 6 low"],
    [6.5692, 6.6864, "Regular 6 mid/low"],
    [6.6864, 6.7772, "Regular 6 mid"],
    [6.7772, 6.8416, "Regular 6 mid/high"],
    [6.8416, 6.906, "Regular 6 high"],
    [6.906, 6.9704, "Regular 7 low"],
    [6.9704, 7.0348, "Regular 7 mid/low"],
    [7.0348, 7.1085, "Regular 7 mid"],
    [7.1085, 7.1915, "Regular 7 mid/high"],
    [7.1915, 7.2745, "Regular 7 high"],
    [7.2745, 7.3575, "Regular 8 low"],
    [7.3575, 7.4405, "Regular 8 mid/low"],
    [7.4405, 7.5096, "Regular 8 mid"],
    [7.5096, 7.5648, "Regular 8 mid/high"],
    [7.5648, 7.62, "Regular 8 high"],
    [7.62, 7.6752, "Regular 9 low"],
    [7.6752, 7.7304, "Regular 9 mid/low"],
    [7.7304, 7.8134, "Regular 9 mid"],
    [7.8134, 7.9242, "Regular 9 mid/high"],
    [7.9242, 8.035, "Regular 9 high"],
    [8.035, 8.1458, "Regular 10 low"],
    [8.1458, 8.2566, "Regular 10 mid/low"],
    [8.2566, 8.357, "Regular 10 mid"],
    [8.357, 8.447, "Regular 10 mid/high"],
    [8.447, 8.537, "Regular 10 high"],
    [8.537, 8.627, "Regular Gamma low"],
    [8.627, 8.717, "Regular Gamma mid/low"],
    [8.717, 8.8079, "Regular Gamma mid"],
    [8.8079, 8.8997, "Regular Gamma mid/high"],
    [8.8997, 8.9915, "Regular Gamma high"],
    [8.9915, 9.0833, "Regular Azimuth low"],
    [9.0833, 9.1751, "Regular Azimuth mid/low"],
    [9.1751, 9.2921, "Regular Azimuth mid"],
    [9.2921, 9.4343, "Regular Azimuth mid/high"],
    [9.4343, 9.5765, "Regular Azimuth high"],
    [9.5765, 9.7187, "Regular Zenith low"],
    [9.7187, 9.8609, "Regular Zenith mid/low"],
    [9.8609, 9.9728, "Regular Zenith mid"],
    [9.9728, 10.0544, "Regular Zenith mid/high"],
    [10.0544, 10.136, "Regular Zenith high"],
    [10.136, 10.2468, "Regular Stellium low"],
    [10.2468, 10.3102, "Regular Stellium mid/low"],
    [10.3102, 10.3737, "Regular Stellium mid"],
    [10.3737, 10.4371, "Regular Stellium mid/high"],
    [10.4371, 10.5006, "Regular Stellium high"],
    [10.5006, 10.564, "Wild 8 low"],
    [10.564, 10.6274, "Wild 8 mid/low"],
    [10.6274, 10.6907, "Wild 8 mid"],
    [10.6907, 10.7539, "Wild 8 mid/high"],
    [10.7539, 10.8171, "Wild 8 high"],
    [10.8171, 10.8803, "Wild 9 low"],
    [10.8803, 10.9435, "Wild 9 mid/low"],
    [10.9435, 11.0067, "Wild 9 mid"],
    [11.0067, 11.0699, "Wild 9 mid/high"],
    [11.0699, 11.1331, "Wild 9 high"]
  ];

  // engine/livedan/js/lib/estimator/intervals/7k-ln.js
  var ln7K2 = [
    [4.836, 4.9704, "LN 3 low"],
    [4.9704, 5.1048, "LN 3 mid/low"],
    [5.1048, 5.2392, "LN 3 mid"],
    [5.2392, 5.3736, "LN 3 mid/high"],
    [5.3736, 5.508, "LN 3 high"],
    [5.508, 5.5592, "LN 4 low"],
    [5.5592, 5.6104, "LN 4 mid/low"],
    [5.6104, 5.6616, "LN 4 mid"],
    [5.6616, 5.7128, "LN 4 mid/high"],
    [5.7128, 5.764, "LN 4 high"],
    [5.764, 5.8824, "LN 5 low"],
    [5.8824, 6.0008, "LN 5 mid/low"],
    [6.0008, 6.1192, "LN 5 mid"],
    [6.1192, 6.2376, "LN 5 mid/high"],
    [6.2376, 6.356, "LN 5 high"],
    [6.356, 6.4708, "LN 6 low"],
    [6.4708, 6.5856, "LN 6 mid/low"],
    [6.5856, 6.7004, "LN 6 mid"],
    [6.7004, 6.8152, "LN 6 mid/high"],
    [6.8152, 6.93, "LN 6 high"],
    [6.93, 6.9372, "LN 7 low"],
    [6.9372, 6.9444, "LN 7 mid/low"],
    [6.9444, 6.9516, "LN 7 mid"],
    [6.9516, 6.9588, "LN 7 mid/high"],
    [6.9588, 7.053, "LN 7 high"],
    [7.053, 7.1472, "LN 8 low"],
    [7.1472, 7.2414, "LN 8 mid/low"],
    [7.2414, 7.3356, "LN 8 mid"],
    [7.3356, 7.4298, "LN 8 mid/high"],
    [7.4298, 7.4872, "LN 8 high"],
    [7.4872, 7.5446, "LN 9 low"],
    [7.5446, 7.602, "LN 9 mid/low"],
    [7.602, 7.6594, "LN 9 mid"],
    [7.6594, 7.7168, "LN 9 mid/high"],
    [7.7168, 7.8572, "LN 9 high"],
    [7.8572, 7.9976, "LN 10 low"],
    [7.9976, 8.138, "LN 10 mid/low"],
    [8.138, 8.2784, "LN 10 mid"],
    [8.2784, 8.4188, "LN 10 mid/high"],
    [8.4188, 8.4938, "LN 10 high"],
    [8.4938, 8.5688, "LN Gamma low"],
    [8.5688, 8.6438, "LN Gamma mid/low"],
    [8.6438, 8.7188, "LN Gamma mid"],
    [8.7188, 8.7938, "LN Gamma mid/high"],
    [8.7938, 8.8878, "LN Gamma high"],
    [8.8878, 8.9818, "LN Azimuth low"],
    [8.9818, 9.0758, "LN Azimuth mid/low"],
    [9.0758, 9.1698, "LN Azimuth mid"],
    [9.1698, 9.2638, "LN Azimuth mid/high"],
    [9.2638, 9.3784, "LN Azimuth high"],
    [9.3784, 9.493, "LN Zenith low"],
    [9.493, 9.6076, "LN Zenith mid/low"],
    [9.6076, 9.7222, "LN Zenith mid"],
    [9.7222, 9.8368, "LN Zenith mid/high"],
    [9.8368, 9.975, "LN Zenith high"],
    [9.975, 10.1132, "LN Stellium low"],
    [10.1132, 10.2514, "LN Stellium mid/low"],
    [10.2514, 10.3896, "LN Stellium mid"],
    [10.3896, 10.5278, "LN Stellium mid/high"],
    [10.5278, 10.666, "LN Stellium high"]
  ];

  // engine/livedan/js/lib/estimator/intervals/10k-rc.js
  var rc10K2 = [
    [1.5427, 1.6496, "Level 0 low"],
    [1.6496, 1.7565, "Level 0 mid/low"],
    [1.7565, 1.8635, "Level 0 mid"],
    [1.8635, 1.9704, "Level 0 mid/high"],
    [1.9704, 2.0773, "Level 0 high"],
    [2.0773, 2.1842, "Level 1 low"],
    [2.1842, 2.2911, "Level 1 mid/low"],
    [2.2911, 2.3889, "Level 1 mid"],
    [2.3889, 2.4778, "Level 1 mid/high"],
    [2.4778, 2.5666, "Level 1 high"],
    [2.5666, 2.6554, "Level 2 low"],
    [2.6554, 2.7443, "Level 2 mid/low"],
    [2.7443, 2.8622, "Level 2 mid"],
    [2.8622, 3.0092, "Level 2 mid/high"],
    [3.0092, 3.1563, "Level 2 high"],
    [3.1563, 3.3033, "Level 3 low"],
    [3.3033, 3.4503, "Level 3 mid/low"],
    [3.4503, 3.5455, "Level 3 mid"],
    [3.5455, 3.5887, "Level 3 mid/high"],
    [3.5887, 3.632, "Level 3 high"],
    [3.632, 3.6752, "Level 4 low"],
    [3.6752, 3.7184, "Level 4 mid/low"],
    [3.7184, 3.7864, "Level 4 mid"],
    [3.7864, 3.879, "Level 4 mid/high"],
    [3.879, 3.9717, "Level 4 high"],
    [3.9717, 4.0643, "Level 5 low"],
    [4.0643, 4.157, "Level 5 mid/low"],
    [4.157, 4.2547, "Level 5 mid"],
    [4.2547, 4.3575, "Level 5 mid/high"],
    [4.3575, 4.4602, "Level 5 high"],
    [4.4602, 4.563, "Level 6 low"],
    [4.563, 4.6658, "Level 6 mid/low"],
    [4.6658, 4.7767, "Level 6 mid"],
    [4.7767, 4.8956, "Level 6 mid/high"],
    [4.8956, 5.0146, "Level 6 high"],
    [5.0146, 5.1335, "Level 7 low"],
    [5.1335, 5.2525, "Level 7 mid/low"],
    [5.2525, 5.3615, "Level 7 mid"],
    [5.3615, 5.4607, "Level 7 mid/high"],
    [5.4607, 5.5598, "Level 7 high"],
    [5.5598, 5.659, "Level 8 low"],
    [5.659, 5.7581, "Level 8 mid/low"],
    [5.7581, 5.8642, "Level 8 mid"],
    [5.8642, 5.9773, "Level 8 mid/high"],
    [5.9773, 6.0904, "Level 8 high"],
    [6.0904, 6.2034, "Level 9 low"],
    [6.2034, 6.3165, "Level 9 mid/low"],
    [6.3165, 6.4809, "Level 9 mid"],
    [6.4809, 6.6967, "Level 9 mid/high"],
    [6.6967, 6.9125, "Level 9 high"],
    [6.9125, 7.1283, "Level 10 low"],
    [7.1283, 7.3441, "Level 10 mid/low"],
    [7.3441, 7.4888, "Level 10 mid"],
    [7.4888, 7.5624, "Level 10 mid/high"],
    [7.5624, 7.6361, "Level 10 high"],
    [7.6361, 7.7097, "Level XI low"],
    [7.7097, 7.7834, "Level XI mid/low"],
    [7.7834, 7.8989, "Level XI mid"],
    [7.8989, 8.0564, "Level XI mid/high"],
    [8.0564, 8.2139, "Level XI high"],
    [8.2139, 8.3714, "Level V low"],
    [8.3714, 8.5289, "Level V mid/low"],
    [8.5289, 8.6864, "Level V mid"],
    [8.6864, 8.8439, "Level V mid/high"],
    [8.8439, 9.0014, "Level V high"]
  ];

  // engine/livedan/js/lib/estimator/intervals/index.js
  var DAN_INDEX2 = {
    4: {
      RC: { default: rc4K2, extended: rcExt4K2 },
      LN: { default: ln4K2, extended: lnExt4K2 }
    },
    6: {
      RC: { default: rc6K2 },
      LN: { default: ln6K2 }
    },
    7: {
      RC: { default: rc7K2, extended: rcExt7K2 },
      LN: { default: ln7K2 }
    },
    10: {
      RC: { default: rc10K2 }
    }
  };

  // engine/livedan/js/lib/estimator/reworkEstimatorUtils.js
  var DAN_MEANS2 = [
    [6.562, "Alpha"],
    [6.957, "Beta"],
    [7.459, "Gamma"],
    [7.939, "Delta"],
    [9.095, "Epsilon"],
    [9.473, "Emik Zeta"],
    [10.162, "Thaumiel Eta"],
    [10.782, "CloverWisp Theta"]
  ];
  function precomputeDanBoundaries2() {
    const means = DAN_MEANS2.map(([mean]) => mean);
    const boundaries = [];
    for (let i = 0; i < DAN_MEANS2.length; i += 1) {
      const mean = means[i];
      const lower = i > 0 ? (means[i - 1] + mean) / 2 : mean - ((means[1] + mean) / 2 - mean);
      const upper = i < means.length - 1 ? (mean + means[i + 1]) / 2 : mean + (mean - means[i - 1]) / 2;
      boundaries.push([lower, upper]);
    }
    return boundaries;
  }
  var DAN_BOUNDARIES2 = precomputeDanBoundaries2();
  function intervalLookup2(sr, table, fallbackLabel) {
    for (const [lower, upper, name] of table) {
      if (lower <= sr && sr <= upper) return name;
    }
    if (sr < table[0][0]) return `< ${table[0][2]}`;
    if (sr > table[table.length - 1][1]) return `> ${table[table.length - 1][2]}`;
    return fallbackLabel;
  }
  function estDiff22(sr, srLN, columnCount2, useExtended = false) {
    const keys = DAN_INDEX2[columnCount2];
    if (!keys) return "Unknown difficulty";
    const rcTable = keys.RC[useExtended ? "extended" : "default"] ?? keys.RC.default;
    const rcDiff = intervalLookup2(sr, rcTable, "Unknown RC difficulty");
    if (srLN <= 0) return rcDiff;
    const lnTable = keys.LN[useExtended ? "extended" : "default"] ?? keys.LN.default;
    const lnDiff = intervalLookup2(srLN, lnTable, "Unknown LN difficulty");
    return `${rcDiff} || ${lnDiff}`;
  }

  // engine/livedan/js/app/modes/mode4k.js
  var DIR = "assets/dan/4k";
  function variantSuffix(suffix) {
    switch (String(suffix || "").toLowerCase()) {
      case "low":
        return "-low";
      case "mid/low":
        return "-mid-low";
      case "mid/high":
        return "-mid-high";
      case "high":
        return "-high";
      default:
        return "";
    }
  }
  var GREEK = /* @__PURE__ */ new Set(["alpha", "beta", "gamma", "delta", "epsilon", "zeta", "eta", "theta", "iota", "kappa"]);
  var mode4k = {
    keys: 4,
    label: "4K",
    rcPrefix: "Reform",
    // 4K LN 表的**首档星数**（4k-ln.js 首档 = [4.832, 4.898, "LN 5 mid"]）。
    //
    // ⚠️ 这是唯一门槛：整图和当前段都用它。星数低于它 = 够不上最弱一档 = 不显示 LN 档位
    // （也不显示 "< 最弱档" 兜底）。运行时实际取值来自 dan.js 的 lnFloorStar()，
    // 直接读区间表首档；这里保留同值只是给模式模块自己参考，改表时记得同步。
    lnMinStar: 4.832,
    maxRank: 20,
    // 4K 的具名档是希腊字母，走 greek 分支，不用这张表
    namedRanks: {},
    // 亮度/转速/呼吸的基准：其它键数以此为 1.0
    glow: { dScale: 1, breatheFrom: 14, breatheSpan: 16, speedScale: 1 },
    badge(kind, tierKey, suffix) {
      if (!tierKey) return null;
      const v = variantSuffix(suffix);
      if (kind === "ln") {
        return `${DIR}/ln/${tierKey}${v}.svg`;
      }
      if (GREEK.has(tierKey)) {
        return `${DIR}/rc/${tierKey}${v}.webp`;
      }
      return `${DIR}/rc/${tierKey}${v}.svg`;
    },
    palette() {
      return null;
    }
  };

  // engine/livedan/js/app/modes/palettes.js
  var IRIDESCENT = ["#ffa8d8", "#c8a8ff", "#a8c8ff", "#8ff0d0", "#a8ecff"];
  var NAMED_PALETTES = {
    // ---- 6K：青绿 → 蓝 → 紫 → 暗紫 → 五彩 ----
    "6:terra": ["#eafff7", "#ccf7e8", "#a8f0d4", "#e6fff9"],
    "6:celestial": ["#eef6ff", "#d2e8ff", "#a8d0ff", "#eaf4ff"],
    "6:mystery": ["#f4eeff", "#ded2ff", "#c0a8ff", "#f0e8ff"],
    "6:nihility": ["#efe9f7", "#d5c8e8", "#b09ad0", "#e8e0f4"],
    "6:finish": IRIDESCENT.slice(),
    // ---- 7K：白里藏青 → 白里藏蓝紫 → 白里藏紫红 → 五彩 ----
    "7:gamma": ["#e8fdff", "#cdf4ff", "#a8ecff", "#e6fbff"],
    "7:azimuth": ["#efeeff", "#d8d6ff", "#b8b2ff", "#eceaff"],
    "7:zenith": ["#ffeef8", "#ffd9ef", "#ffb8e0", "#ffe8f4"],
    "7:stellium": IRIDESCENT.slice()
  };
  function namedPalette(keys, tierKey) {
    if (!tierKey) return null;
    return NAMED_PALETTES[`${keys}:${tierKey}`] || null;
  }

  // engine/livedan/js/app/modes/mode6k.js
  var DIR2 = "assets/dan/6k";
  var mode6k = {
    keys: 6,
    label: "6K",
    rcPrefix: "Regular",
    // 6K LN 表的**首档星数**（6k-ln.js 首档 = [3.530, 3.718, "LN 0 low"]）。
    //
    // ⚠️ 这是唯一门槛：整图和当前段都用它。星数低于它 = 够不上最弱一档 = 不显示 LN 档位
    // （也不显示 "< 最弱档" 兜底）。运行时实际取值来自 dan.js 的 lnFloorStar()，
    // 直接读区间表首档；这里保留同值只是给模式模块自己参考，改表时记得同步。
    lnMinStar: 3.53,
    maxRank: 14,
    namedRanks: { terra: 10, celestial: 11, mystery: 12, nihility: 13, finish: 14 },
    // 6K 整体比 4K 难：难度系数 ×1.5，从 7dan 起呼吸，转速同步 +50%
    glow: { dScale: 1.5, breatheFrom: 7, breatheSpan: 7, speedScale: 1.5 },
    badge(kind, tierKey, suffix) {
      if (!tierKey) return null;
      const v = variantSuffix(suffix);
      return `${DIR2}/${kind === "ln" ? "ln" : "rc"}/${tierKey}${v}.svg`;
    },
    palette(tierKey) {
      return namedPalette(6, tierKey);
    }
  };

  // engine/livedan/js/app/modes/mode7k.js
  var DIR3 = "assets/dan/7k";
  var mode7k = {
    keys: 7,
    label: "7K",
    rcPrefix: "Regular",
    // 7K LN 表的**首档星数**（7k-ln.js 首档 = [4.836, 4.9704, "LN 3 low"]）。
    //
    // ⚠️ 这是唯一门槛：整图和当前段都用它。星数低于它 = 够不上最弱一档 = 不显示 LN 档位
    // （也不显示 "< 最弱档" 兜底）。运行时实际取值来自 dan.js 的 lnFloorStar()，
    // 直接读区间表首档；这里保留同值只是给模式模块自己参考，改表时记得同步。
    lnMinStar: 4.836,
    maxRank: 14,
    namedRanks: { gamma: 11, azimuth: 12, zenith: 13, stellium: 14 },
    glow: { dScale: 1.5, breatheFrom: 7, breatheSpan: 7, speedScale: 1.5 },
    badge(kind, tierKey, suffix) {
      if (!tierKey) return null;
      const v = variantSuffix(suffix);
      return `${DIR3}/${kind === "ln" ? "ln" : "rc"}/${tierKey}${v}.svg`;
    },
    palette(tierKey) {
      return namedPalette(7, tierKey);
    }
  };

  // engine/livedan/js/app/modes/index.js
  var MODES = {
    4: mode4k,
    6: mode6k,
    7: mode7k
  };
  function getMode(keys) {
    return MODES[Number(keys)] || null;
  }
  function hasDanTable(keys) {
    return Boolean(getMode(keys));
  }

  // engine/livedan/js/app/dan.js
  var TIER_RE = /^(low|mid\/low|mid|mid\/high|high)$/i;
  var GREEK2 = [
    ["Alpha", "\u03B1"],
    ["Beta", "\u03B2"],
    ["Gamma", "\u03B3"],
    ["Delta", "\u03B4"],
    ["Epsilon", "\u03B5"],
    ["Emik Zeta", "\u03B6"],
    ["Thaumiel Eta", "\u03B7"],
    ["CloverWisp Theta", "\u03B8"],
    ["Iota", "\u03B9"],
    ["Kappa", "\u03BA"],
    ["Lambda", "\u03BB"],
    ["Mu", "\u03BC"],
    ["Nu", "\u03BD"],
    ["Xi", "\u03BE"],
    ["Omicron", "\u03BF"],
    ["Pi", "\u03C0"],
    ["Rho", "\u03C1"]
  ];
  var GREEK_BY_LOWER = new Map(GREEK2.map(([name, symbol], index) => [name.toLowerCase(), { name, symbol, index }]));
  var LN_NAMED_RANKS = {
    "ln terra": 16,
    "ln celestial": 17,
    "ln mystery": 18,
    "ln nihility": 19,
    "ln finish": 20,
    "ln gamma": 16,
    "ln azimuth": 17,
    "ln zenith": 18,
    "ln stellium": 19
  };
  var ROMAN = { I: 1, II: 2, III: 3, IV: 4, V: 5, VI: 6, VII: 7, VIII: 8, IX: 9, X: 10, XI: 11, XII: 12 };
  function hasDanTable2(keys) {
    return hasDanTable(keys);
  }
  function lnFloorStar(keys, extended = false) {
    const table = lnTableOf(keys, extended);
    return table ? Number(table[0][0]) : Number.POSITIVE_INFINITY;
  }
  function lnTableOf(keys, extended = false) {
    const entry = DAN_INDEX2[Number(keys)];
    if (!entry || !entry.LN) return null;
    const table = entry.LN[extended ? "extended" : "default"] ?? entry.LN.default;
    return Array.isArray(table) && table.length ? table : null;
  }
  function hasLnTable(keys, extended = false) {
    return Boolean(lnTableOf(keys, extended));
  }
  function resolveLnLabel(star, keys, extended = false, hasLn = false) {
    if (!hasLn || !hasLnTable(keys, extended)) return { label: "", belowFloor: false };
    const floor = lnFloorStar(keys, extended);
    const value = Number(star);
    if (!Number.isFinite(value) || value < floor) return { label: "", belowFloor: true };
    const raw = formatLn(value, keys, extended);
    if (!raw || raw.startsWith("<")) return { label: "", belowFloor: true };
    return { label: raw, belowFloor: false };
  }
  function formatRc(star, keys, extended = false) {
    if (!Number.isFinite(star)) return "";
    if (!hasDanTable2(keys)) return "";
    const text = String(estDiff22(star, 0, keys, extended) || "");
    if (!text || /unknown/i.test(text)) return "";
    return text;
  }
  function formatLn(star, keys, extended = false) {
    if (!Number.isFinite(star) || star <= 0) return "";
    if (!hasLnTable(keys, extended)) return "";
    const text = String(estDiff22(0, star, keys, extended) || "");
    const parts = text.split("||");
    if (parts.length < 2) return "";
    const ln = parts[1].trim();
    if (!ln || /unknown/i.test(ln)) return "";
    return ln;
  }
  function stripPrefix(text) {
    let prefix = "";
    let body = String(text || "").trim();
    if (body.startsWith("<") || body.startsWith(">")) {
      prefix = body[0];
      body = body.slice(1).trim();
    }
    return { prefix, body };
  }
  function splitTier(body) {
    const parts = body.split(" ");
    const last = parts[parts.length - 1] || "";
    if (TIER_RE.test(last)) {
      return { family: body.slice(0, body.length - last.length).trim(), suffix: last.toLowerCase() };
    }
    return { family: body, suffix: "" };
  }
  function parseRc(text, keys) {
    const { prefix, body } = stripPrefix(text);
    if (!body) return null;
    const { family, suffix } = splitTier(body);
    const lower = family.toLowerCase();
    const mode = getMode(keys);
    let rank = Number.NaN;
    let big = family;
    let english = "";
    let named = "";
    let kind = "";
    let tierKey = "";
    const reform = /^reform\s+(\d+)$/i.exec(family);
    const intro = /^intro\s+(\d+)$/i.exec(family);
    const regular = /^regular\s+(\d+)$/i.exec(family);
    const wild = /^wild\s+(\d+)$/i.exec(family);
    const level = /^level\s+(.+)$/i.exec(family);
    const namedMatch = /^(?:regular\s+)?([a-z]+)$/i.exec(family);
    if (reform) {
      kind = "reform";
      rank = Number(reform[1]);
      tierKey = String(rank);
      big = `Reform ${rank}`;
    } else if (intro) {
      kind = "intro";
      rank = Number(intro[1]) / 3 - 0.6;
      tierKey = intro[1];
      big = `Intro ${intro[1]}`;
    } else if (regular) {
      kind = "regular";
      rank = Number(regular[1]);
      tierKey = String(rank);
      big = `Regular ${rank}`;
    } else if (wild) {
      kind = "wild";
      rank = 10 + Number(wild[1]);
      tierKey = `wild-${Number(wild[1])}`;
      big = `Wild ${Number(wild[1])}`;
    } else if (level) {
      kind = "level";
      const raw = level[1].trim();
      rank = Number.isFinite(Number(raw)) ? Number(raw) : ROMAN[raw.toUpperCase()] ?? Number.NaN;
      tierKey = String(raw).toLowerCase();
      big = `Level ${raw.toUpperCase()}`;
    } else if (namedMatch && mode && mode.namedRanks[namedMatch[1].toLowerCase()] !== void 0) {
      kind = "regular";
      tierKey = namedMatch[1].toLowerCase();
      named = tierKey.charAt(0).toUpperCase() + tierKey.slice(1);
      rank = mode.namedRanks[tierKey];
      big = named;
    } else if (GREEK_BY_LOWER.has(lower)) {
      const greek = GREEK_BY_LOWER.get(lower);
      kind = "greek";
      rank = 11 + greek.index;
      tierKey = greek.name.split(" ").pop().toLowerCase();
      big = greek.symbol;
      english = greek.name;
    }
    if (prefix === "<") rank = Number.isFinite(rank) ? Math.min(rank, -0.5) : -0.5;
    const numbered = kind === "regular" || kind === "wild" || kind === "level";
    const hasDan = Number.isFinite(rank) && (numbered ? rank >= 0 : rank > 0);
    if (!Number.isFinite(rank)) rank = 0;
    return {
      raw: String(text || "").trim(),
      prefix,
      family,
      suffix,
      kind,
      tierKey,
      named,
      big,
      english,
      rank,
      hasDan,
      color: rcColor(rank, hasDan)
    };
  }
  function parseLn(text, keys) {
    const { prefix, body } = stripPrefix(text);
    if (!body) return null;
    const { family, suffix } = splitTier(body);
    const lower = family.toLowerCase();
    const mode = getMode(keys);
    const numeric = /^(?:hypersovae\s+|lnlism\s+)?ln\s+(\d+)$/i.exec(family);
    let rank = Number.NaN;
    let big = family;
    let english = "";
    let tierKey = "";
    if (numeric) {
      rank = Number(numeric[1]);
      tierKey = String(rank);
      big = `LN ${rank}`;
      if (/^hypersovae/i.test(family)) english = "Hypersovae";
      else if (/^lnlism/i.test(family)) english = "Lnlism";
    } else {
      const bare = lower.replace(/^ln\s+/, "");
      if (mode && mode.namedRanks[bare] !== void 0) {
        rank = mode.namedRanks[bare];
        tierKey = bare;
        big = bare.charAt(0).toUpperCase() + bare.slice(1);
      } else if (LN_NAMED_RANKS[lower]) {
        rank = LN_NAMED_RANKS[lower];
        tierKey = lower.replace(/^ln\s+/, "");
        big = tierKey.charAt(0).toUpperCase() + tierKey.slice(1);
      } else {
        rank = 0;
      }
    }
    if (prefix === "<") rank = Math.min(rank, 4.5);
    return {
      raw: String(text || "").trim(),
      prefix,
      family,
      tierKey,
      number: numeric ? Number(numeric[1]) : null,
      suffix,
      big,
      english,
      rank,
      hasDan: Number.isFinite(rank) && rank > 0,
      color: lnColor(rank)
    };
  }
  function rcColor(rank, hasDan) {
    if (!Number.isFinite(rank)) return "#8a93a6";
    const valid = hasDan === void 0 ? rank >= 0.2 : Boolean(hasDan);
    if (!valid) return "#8a93a6";
    if (rank < 2) return "#7dd3fc";
    if (rank < 4) return "#4fffd5";
    if (rank < 6) return "#d3f557";
    if (rank < 8) return "#fda265";
    if (rank < 10) return "#f94d79";
    if (rank < 12) return "#e0529c";
    if (rank < 14) return "#b76cf0";
    return "#8f6bff";
  }
  function lnColor(rank) {
    if (!Number.isFinite(rank)) return "#8a93a6";
    if (rank < 6) return "#7dd3fc";
    if (rank < 8) return "#4fffd5";
    if (rank < 10) return "#d3f557";
    if (rank < 12) return "#fda265";
    if (rank < 14) return "#e0529c";
    return "#b76cf0";
  }

  // engine/livedan/js/lib/parser/osuTimeSlice.js
  var KEEP_AS_IS_SECTIONS = /* @__PURE__ */ new Set([
    "[General]",
    "[Editor]",
    "[Metadata]",
    "[Difficulty]",
    "[Colours]"
  ]);
  var SECTION_EVENTS = "[Events]";
  var SECTION_TIMING = "[TimingPoints]";
  var SECTION_OBJECTS = "[HitObjects]";
  var TIMING_UNINHERITED_INDEX = 6;
  function isSectionHeader(line) {
    return line.startsWith("[") && line.endsWith("]");
  }
  function parseTimingPoint(line) {
    const parts = line.split(",");
    if (parts.length < 2) {
      return null;
    }
    const t = Number.parseFloat(parts[0]);
    const beatLength = Number.parseFloat(parts[1]);
    if (!Number.isFinite(t) || !Number.isFinite(beatLength)) {
      return null;
    }
    const raw = parts.length > TIMING_UNINHERITED_INDEX && parts[TIMING_UNINHERITED_INDEX] ? Number.parseInt(parts[TIMING_UNINHERITED_INDEX], 10) : 1;
    return { t: Math.trunc(t), uninherited: raw === 1 };
  }
  function parseObjectWindow(line) {
    const parts = line.split(",");
    if (parts.length < 4) {
      return null;
    }
    const start = Number.parseInt(parts[2], 10);
    const type = Number.parseInt(parts[3], 10);
    if (!Number.isFinite(start) || !Number.isFinite(type)) {
      return null;
    }
    let end = start;
    if ((type & 128) !== 0 && parts.length >= 6) {
      const endRaw = Number.parseInt(String(parts[5]).split(":")[0], 10);
      if (Number.isFinite(endRaw)) {
        end = endRaw;
      }
    }
    return { start, end };
  }
  function parseBreakWindow(line) {
    const parts = line.split(",");
    if (parts.length < 3) {
      return null;
    }
    const head = parts[0].trim();
    if (head !== "2" && head !== "Break") {
      return null;
    }
    const start = Number.parseInt(parts[1], 10);
    const end = Number.parseInt(parts[2], 10);
    if (!Number.isFinite(start) || !Number.isFinite(end)) {
      return null;
    }
    return { start, end };
  }
  function sliceOsuTextByTimeRange(rawText, startMs, endMs) {
    const text = typeof rawText === "string" ? rawText : "";
    const a = Number(startMs);
    const b = Number(endMs);
    if (!Number.isFinite(a) || !Number.isFinite(b)) {
      return { text, objectCount: 0, timingPointCount: 0 };
    }
    const rangeStart = Math.min(a, b);
    const rangeEnd = Math.max(a, b);
    const lines = text.split(/\r?\n/);
    const sections = [];
    let current = { header: "", lines: [] };
    for (const line of lines) {
      if (isSectionHeader(line)) {
        if (current.header || current.lines.length > 0) {
          sections.push(current);
        }
        current = { header: line.trim(), lines: [] };
        continue;
      }
      current.lines.push(line);
    }
    if (current.header || current.lines.length > 0) {
      sections.push(current);
    }
    const allTiming = [];
    for (const section of sections) {
      if (section.header !== SECTION_TIMING) {
        continue;
      }
      for (const line of section.lines) {
        const parsed = parseTimingPoint(line);
        if (parsed) {
          allTiming.push({ ...parsed, raw: line });
        }
      }
    }
    let objectCount = 0;
    let timingPointCount = 0;
    const output = [];
    for (const section of sections) {
      if (section.header) {
        output.push(section.header);
      }
      if (section.header === SECTION_TIMING) {
        const kept = selectTimingPoints(allTiming, rangeStart, rangeEnd);
        for (const point of kept) {
          output.push(point.raw);
        }
        timingPointCount += kept.length;
        continue;
      }
      if (section.header === SECTION_OBJECTS) {
        for (const line of section.lines) {
          if (!line.trim()) {
            continue;
          }
          const window = parseObjectWindow(line);
          if (!window) {
            output.push(line);
            continue;
          }
          if (window.start <= rangeEnd && window.end >= rangeStart) {
            output.push(line);
            objectCount += 1;
          }
        }
        continue;
      }
      if (section.header === SECTION_EVENTS) {
        for (const line of section.lines) {
          if (!line.trim()) {
            continue;
          }
          const window = parseBreakWindow(line);
          if (!window) {
            output.push(line);
            continue;
          }
          if (window.start <= rangeEnd && window.end >= rangeStart) {
            output.push(line);
          }
        }
        continue;
      }
      if (section.header && !KEEP_AS_IS_SECTIONS.has(section.header)) {
        for (const line of section.lines) {
          if (line.trim()) {
            output.push(line);
          }
        }
        continue;
      }
      for (const line of section.lines) {
        output.push(line);
      }
    }
    while (output.length > 0 && output[output.length - 1] === "") {
      output.pop();
    }
    return {
      text: `${output.join("\n")}
`,
      objectCount,
      timingPointCount
    };
  }
  function selectTimingPoints(allTiming, rangeStart, rangeEnd) {
    if (allTiming.length === 0) {
      return [];
    }
    const keepIndexes = /* @__PURE__ */ new Set();
    let lastUninheritedBefore = -1;
    let lastInheritedBefore = -1;
    let firstUninherited = -1;
    for (let i = 0; i < allTiming.length; i += 1) {
      const point = allTiming[i];
      if (point.uninherited && firstUninherited < 0) {
        firstUninherited = i;
      }
      if (point.t >= rangeStart && point.t <= rangeEnd) {
        keepIndexes.add(i);
        continue;
      }
      if (point.t < rangeStart) {
        if (point.uninherited) {
          lastUninheritedBefore = i;
        } else {
          lastInheritedBefore = i;
        }
      }
    }
    if (lastUninheritedBefore >= 0) {
      keepIndexes.add(lastUninheritedBefore);
    } else if (firstUninherited >= 0) {
      keepIndexes.add(firstUninherited);
    }
    if (lastInheritedBefore >= 0) {
      keepIndexes.add(lastInheritedBefore);
    }
    return [...keepIndexes].sort((ia, ib) => allTiming[ia].t - allTiming[ib].t || ia - ib).map((index) => allTiming[index]);
  }

  // engine/livedan/js/app/segment.js
  function overrideFor(analysis, kind, from) {
    const table = analysis?.segmentOverride?.[kind];
    if (!Array.isArray(table) || !table.length) return null;
    for (const entry of table) {
      if (from >= entry.from && from < entry.to) return entry;
    }
    const last = table[table.length - 1];
    if (last && from >= last.from && from <= last.to + 100) return last;
    return null;
  }
  function parseTimingPoints2(text) {
    let section = "";
    const points = [];
    for (const line of text.split(/\r?\n/)) {
      if (line.startsWith("[") && line.endsWith("]")) {
        section = line;
        continue;
      }
      if (section !== "[TimingPoints]" || !line.trim()) continue;
      const parts = line.split(",");
      const time = Number(parts[0]);
      const beatLength = Number(parts[1]);
      const meter = Number(parts[2]) || 4;
      const uninherited = parts.length > 6 ? Number(parts[6]) === 1 : true;
      if (Number.isFinite(time) && Number.isFinite(beatLength) && beatLength > 0 && uninherited) {
        points.push({ time, beatLength, meter });
      }
    }
    points.sort((a, b) => a.time - b.time);
    return points;
  }
  var MIN_SEGMENT_NOTES = 20;
  function noteStream(analysis) {
    if (analysis.__notes) return analysis.__notes;
    const notes = [];
    let section = "";
    for (const line of String(analysis.text || "").split(/\r?\n/)) {
      if (line.startsWith("[") && line.endsWith("]")) {
        section = line;
        continue;
      }
      if (section !== "[HitObjects]" || !line.trim()) continue;
      const parts = line.split(",");
      const t = Number(parts[2]);
      const type = Number(parts[3]) || 0;
      if (Number.isFinite(t)) notes.push({ t, ln: (type & 128) !== 0 });
    }
    notes.sort((a, b) => a.t - b.t);
    analysis.__notes = notes;
    return notes;
  }
  function lnRatioOf(analysis, from, to) {
    const notes = noteStream(analysis);
    let total = 0;
    let ln = 0;
    for (const n of notes) {
      if (n.t < from) continue;
      if (n.t >= to) break;
      total += 1;
      if (n.ln) ln += 1;
    }
    return total ? ln / total : 0;
  }
  function markVibro(analysis, segments) {
    for (const seg of segments) seg.vibro = false;
    return segments;
  }
  function estimateRange(analysis, from, to, { withLn = true } = {}) {
    const clampedFrom = Math.max(from, 0);
    const clampedTo = Math.max(clampedFrom + 100, to);
    const source = analysis.sliceInput?.(clampedFrom, clampedTo) ?? analysis.text;
    const sliced = sliceOsuTextByTimeRange(source, clampedFrom, clampedTo);
    const result = { rc: null, ln: null, lnTotal: 0, notes: sliced.objectCount, lnRatio: 0 };
    if (sliced.objectCount < 2) return result;
    const rcOverride = overrideFor(analysis, "rc", clampedFrom);
    const lnOverride = overrideFor(analysis, "ln", clampedFrom);
    let parser;
    try {
      parser = new OsuFileParser2(sliced.text);
      parser.process();
    } catch {
      if (rcOverride && Number.isFinite(rcOverride.star)) {
        result.rc = rcOverride.star;
        result.ln = lnOverride && Number.isFinite(lnOverride.star) ? lnOverride.star : null;
      }
      return result;
    }
    try {
      const rc = calculate2(
        sliced.text,
        analysis.mods.rate,
        analysis.mods.odFlag,
        analysis.mods.cvtFlag,
        { lengthFactorOverride: analysis.rcFactor, withMeta: true },
        parser
      );
      if (rc && typeof rc === "object") {
        result.lnRatio = Number(rc.lnRatio) || 0;
      }
      if (rcOverride && Number.isFinite(rcOverride.star)) {
        result.rc = rcOverride.star;
      } else if (rc && typeof rc === "object" && Number.isFinite(rc.star)) {
        result.rc = Number(rc.star);
      }
    } catch (error) {
      console.warn("[ManiaLiveDan] segment RC estimate failed", error);
      if (rcOverride && Number.isFinite(rcOverride.star)) result.rc = rcOverride.star;
      return result;
    }
    if (withLn) {
      if (lnOverride && Number.isFinite(lnOverride.star)) {
        result.ln = lnOverride.star;
        result.lnFromOverride = true;
        return result;
      }
      try {
        const ln = calculateLN2(
          sliced.text,
          analysis.mods.rate,
          analysis.mods.odFlag,
          analysis.mods.cvtFlag,
          { lengthFactorOverride: analysis.lnFactor },
          parser
        );
        if (ln && typeof ln === "object" && Number.isFinite(ln.star)) {
          result.ln = Number(ln.star);
        }
        if (ln && typeof ln === "object" && Number.isFinite(ln.totalNotes)) {
          result.lnTotal = Number(ln.totalNotes);
        }
      } catch {
      }
    }
    return result;
  }
  function buildBarGrid(text, start, end) {
    const timing = parseTimingPoints2(text);
    const boundaries = /* @__PURE__ */ new Set([Math.round(start)]);
    if (timing.length) {
      for (let i = 0; i < timing.length; i += 1) {
        const point = timing[i];
        const nextTime = timing[i + 1] ? timing[i + 1].time : end + 1;
        const barMs = point.beatLength * point.meter;
        if (!Number.isFinite(barMs) || barMs < 200) continue;
        const phaseStart = Math.max(start, point.time);
        const offset = ((phaseStart - point.time) % barMs + barMs) % barMs;
        let t = phaseStart + (offset > 1 ? barMs - offset : 0);
        for (; t < Math.min(end, nextTime); t += barMs) {
          if (t > start + 300) boundaries.add(Math.round(t));
        }
        if (point.time > start + 300 && point.time < end) boundaries.add(Math.round(point.time));
      }
    }
    boundaries.add(Math.round(end));
    let sorted = [...boundaries].filter((t) => t >= start && t <= end).sort((a, b) => a - b);
    const MAX_UNITS = 120;
    if (sorted.length - 1 > MAX_UNITS) {
      const stride = Math.ceil((sorted.length - 1) / MAX_UNITS);
      sorted = sorted.filter((_, index) => index % stride === 0 || index === sorted.length - 1);
    }
    const bars = [];
    for (let i = 0; i < sorted.length - 1; i += 1) {
      const from = sorted[i];
      const to = sorted[i + 1];
      if (to - from >= 250) bars.push({ from, to });
    }
    if (!bars.length) bars.push({ from: start, to: end });
    return bars;
  }
  function weightMean(currentValue, currentWeight, nextValue, nextWeight) {
    const total = currentWeight + nextWeight;
    if (!total) return currentValue;
    return (currentValue * currentWeight + nextValue * nextWeight) / total;
  }
  function buildSegment(analysis, index, from, to, final) {
    const keys = analysis.keys;
    const rc = Number.isFinite(final.rc) ? final.rc : null;
    const ln = Number.isFinite(final.ln) ? final.ln : 0;
    const rcLabel = formatRc(rc, keys, APP.extendedRange);
    const rcParsed = parseRc(rcLabel, keys);
    const sectionHasLn = Number(final.lnRatio) > 0 || Number(final.lnTotal) > 0 || ln > 0;
    const lnResolved = resolveLnLabel(ln, keys, APP.extendedRange, sectionHasLn);
    const lnParsed = lnResolved.label ? parseLn(lnResolved.label, keys) : null;
    return {
      index,
      from,
      to,
      rc,
      // ln 保留原始星数（即使够不上门槛），调试/时间轴配色要用；
      // 「显不显示档位」只看 lnLabel 是否为空。
      ln,
      notes: final.notes,
      lnRatio: final.lnRatio,
      // 这一段有没有长条（段级事实；显示层用它区分「没 LN」和「有 LN 但不够难」）
      hasLnNotes: sectionHasLn,
      rcLabel: rcLabel.startsWith("<") ? "" : rcLabel,
      // 空 = 不显示 LN 档位（没长条 / 没有 LN 表 / 低于首档）
      lnLabel: lnResolved.label,
      // true = 这一段有长条但低于首档（lnLabel 为空）
      lnBelowFloor: lnResolved.belowFloor,
      color: rcParsed?.color || "#8a93a6",
      lnColor: lnParsed?.color || "#7dd3fc"
    };
  }
  function barSegments(analysis) {
    const bars = buildBarGrid(analysis.text, analysis.start, analysis.end);
    const barResults = bars.map((bar) => ({
      ...bar,
      // 合并阶段只需要 RC 星数；LN 用**占比**参与合并判断（不跑 LN 算法，直接从音符流数），
      // 最终段的 LN 星数仍然只在最后算一次，成本没变。
      ...estimateRange(analysis, bar.from, bar.to, { withLn: false }),
      lnRatio: lnRatioOf(analysis, bar.from, bar.to),
      weight: Math.max(1, bar.to - bar.from)
    }));
    const mergeDelta = Number(APP.segmentMergeDelta) || 0.35;
    const mergeLnDelta = Number(APP.segmentMergeLnDelta) || 0.25;
    const maxMs = Number(APP.segmentMaxMs) || 32e3;
    const minMs = Number(APP.segmentMinMs) || 4e3;
    const merged = [];
    for (const bar of barResults) {
      const prev = merged[merged.length - 1];
      if (prev && prev.rc === null && bar.rc === null) {
        prev.to = bar.to;
        prev.notes += bar.notes;
        prev.weight += bar.weight;
        continue;
      }
      if (prev && Number.isFinite(prev.rc) && Number.isFinite(bar.rc) && Math.abs(bar.rc - prev.rc) <= mergeDelta && Math.abs((bar.lnRatio || 0) - (Number.isFinite(prev.lastLnRatio) ? prev.lastLnRatio : prev.lnRatio || 0)) <= mergeLnDelta && bar.to - prev.from <= maxMs) {
        prev.to = bar.to;
        prev.notes += bar.notes;
        prev.rc = weightMean(prev.rc, prev.weight, bar.rc, bar.weight);
        prev.lnRatio = (prev.lnRatio * prev.weight + (bar.lnRatio || 0) * bar.weight) / (prev.weight + bar.weight);
        prev.lastLnRatio = bar.lnRatio;
        prev.weight += bar.weight;
        prev.ln = Number.isFinite(bar.ln) && (!Number.isFinite(prev.ln) || bar.ln > prev.ln) ? bar.ln : prev.ln;
      } else {
        merged.push({ ...bar });
      }
    }
    let changed = true;
    while (changed && merged.length > 1) {
      changed = false;
      for (let i = 0; i < merged.length; i += 1) {
        const seg = merged[i];
        if (seg.to - seg.from >= minMs && (Number(seg.notes) || 0) >= MIN_SEGMENT_NOTES) continue;
        const prev = merged[i - 1];
        const next = merged[i + 1];
        const prevDiff = prev && Number.isFinite(prev.rc) && Number.isFinite(seg.rc) ? Math.abs(prev.rc - seg.rc) : Infinity;
        const nextDiff = next && Number.isFinite(next.rc) && Number.isFinite(seg.rc) ? Math.abs(next.rc - seg.rc) : Infinity;
        const target = prevDiff <= nextDiff ? prev : next;
        if (!target) continue;
        if (target === prev) {
          prev.to = seg.to;
          prev.notes += seg.notes;
          prev.rc = weightMean(prev.rc, prev.weight, seg.rc, seg.weight);
          prev.weight += seg.weight;
        } else {
          next.from = seg.from;
          next.notes += seg.notes;
          next.rc = weightMean(next.rc, next.weight, seg.rc, seg.weight);
          next.weight += seg.weight;
        }
        merged.splice(i, 1);
        changed = true;
        break;
      }
    }
    const segments = merged.map((seg, index) => buildSegment(analysis, index, seg.from, seg.to, estimateRange(analysis, seg.from, seg.to)));
    return markVibro(analysis, segments);
  }
  function graphLocalSeries(graph, start, end, rate) {
    const rawTimes = graph.times || [];
    const values = graph.values || [];
    if (rawTimes.length < 4) return [];
    const times = rawTimes.map((t) => t * rate);
    const n = times.length;
    const prefixV = [0];
    const prefixW = [0];
    for (let i = 0; i < n; i += 1) {
      const t0 = times[i];
      const t1 = i + 1 < n ? times[i + 1] : Math.max(end, t0 + 1);
      const w = Math.max(1, t1 - t0);
      prefixV.push(prefixV[prefixV.length - 1] + values[i] * w);
      prefixW.push(prefixW[prefixW.length - 1] + w);
    }
    const windowMs = Math.max(200, Number(APP.segmentCurveWindowMs) || 1200);
    const lookaheadMs = Math.max(0, Number(APP.segmentCurveLookaheadMs) || 0);
    const stepMs = 250;
    const series = [];
    for (let t = start; t <= end; t += stepMs) {
      let value = sampleWindow(t - windowMs, t + lookaheadMs);
      if (!value.samples) value = sampleWindow(t - windowMs, t + windowMs);
      series.push({ t, v: value.v });
    }
    return series;
    function sampleWindow(lo, hi) {
      let a = 0;
      let b = n;
      while (a < b) {
        const m = a + b >> 1;
        if (times[m] < lo) a = m + 1;
        else b = m;
      }
      let c = a;
      while (c < n && times[c] < hi) c += 1;
      const w = prefixW[c] - prefixW[a];
      return { v: w > 0 ? (prefixV[c] - prefixV[a]) / w : 0, samples: c - a };
    }
  }
  function findSeriesSegments(series, delta, minMs, stepMs) {
    const minSteps = Math.max(2, Math.ceil(minMs / stepMs));
    const segments = [];
    let start = 0;
    while (start < series.length - 1) {
      let sum = 0;
      let count = 0;
      let boundary = null;
      for (let i = start; i < series.length; i += 1) {
        sum += series[i].v;
        count += 1;
        if (i - start < minSteps) continue;
        const mean = sum / count;
        let recentSum = 0;
        let recentCount = 0;
        for (let k = Math.max(start, i - 4); k <= i; k += 1) {
          recentSum += series[k].v;
          recentCount += 1;
        }
        if (Math.abs(recentSum / recentCount - mean) <= delta) continue;
        let j = i;
        while (j > start + 1 && Math.abs(series[j - 1].v - mean) > delta * 0.7) j -= 1;
        if (j > start + 1 && series[i].t - series[start].t >= minMs) {
          boundary = j;
          break;
        }
      }
      if (boundary === null) {
        const level2 = series.slice(start).reduce((acc, p) => acc + p.v, 0) / (series.length - start);
        segments.push({ from: series[start].t, to: series[series.length - 1].t, level: level2 });
        break;
      }
      let levelSum = 0;
      for (let k = start; k < boundary; k += 1) levelSum += series[k].v;
      const level = levelSum / (boundary - start);
      segments.push({ from: series[start].t, to: series[boundary].t, level });
      start = boundary;
    }
    return segments;
  }
  function snapBoundaries(segments, noteTimes, toleranceMs) {
    const snap = (t) => {
      let lo = 0;
      let hi = noteTimes.length - 1;
      let best = t;
      let bestDiff = toleranceMs;
      while (lo <= hi) {
        const mid = lo + hi >> 1;
        const diff = Math.abs(noteTimes[mid] - t);
        if (diff < bestDiff) {
          bestDiff = diff;
          best = noteTimes[mid];
        }
        if (noteTimes[mid] < t) lo = mid + 1;
        else hi = mid - 1;
      }
      return best;
    };
    for (let i = 0; i < segments.length - 1; i += 1) {
      const snapped = snap(segments[i].to);
      if (snapped > segments[i].from + 300 && snapped < segments[i + 1].to - 300) {
        segments[i].to = snapped;
        segments[i + 1].from = snapped;
      }
    }
  }
  function mergeShortSegments(segments, minMs, delta) {
    const merged = segments.map((seg) => ({ ...seg }));
    let changed = true;
    while (changed && merged.length > 1) {
      changed = false;
      for (let i = 0; i < merged.length; i += 1) {
        const seg = merged[i];
        if (seg.to - seg.from >= minMs && (Number(seg.notes) || 0) >= MIN_SEGMENT_NOTES) continue;
        const prev = merged[i - 1];
        const next = merged[i + 1];
        const prevDiff = prev ? Math.abs(prev.level - seg.level) : Infinity;
        const nextDiff = next ? Math.abs(next.level - seg.level) : Infinity;
        const target = prevDiff <= nextDiff ? prev : next;
        const diff = Math.min(prevDiff, nextDiff);
        if (!target || diff > delta * 1.2) continue;
        if (target === prev) {
          const total = prev.to - prev.from + (seg.to - seg.from);
          prev.level = (prev.level * (prev.to - prev.from) + seg.level * (seg.to - seg.from)) / total;
          prev.to = seg.to;
        } else {
          const total = next.to - next.from + (seg.to - seg.from);
          next.level = (next.level * (next.to - next.from) + seg.level * (seg.to - seg.from)) / total;
          next.from = seg.from;
        }
        merged.splice(i, 1);
        changed = true;
        break;
      }
    }
    return merged;
  }
  function finalizeSegments(analysis, ranges) {
    const segments = ranges.map((seg, index) => buildSegment(analysis, index, Math.round(seg.from), Math.round(seg.to), estimateRange(analysis, seg.from, seg.to)));
    return markVibro(analysis, segments);
  }
  function mergeSimilarSegments(segments, delta, maxMs, analysis) {
    const lnDelta = Number(APP.segmentMergeLnDelta) || 0.25;
    const merged = [];
    for (const seg of segments) {
      const segLn = lnRatioOf(analysis, seg.from, seg.to);
      const prev = merged[merged.length - 1];
      const prevLn = prev ? Number.isFinite(prev.lastLn) ? prev.lastLn : prev.lnRatio : null;
      const lnOk = prevLn === null || Math.abs(segLn - prevLn) <= lnDelta;
      if (prev && Math.abs(prev.level - seg.level) <= delta * 0.6 && seg.to - prev.from <= maxMs && lnOk) {
        const prevWeight = prev.to - prev.from;
        const segWeight = seg.to - seg.from;
        prev.level = (prev.level * prevWeight + seg.level * segWeight) / (prevWeight + segWeight);
        prev.lnRatio = ((prev.lnRatio || 0) * prevWeight + segLn * segWeight) / (prevWeight + segWeight);
        prev.lastLn = segLn;
        prev.to = seg.to;
      } else {
        merged.push({ ...seg, lnRatio: segLn, lastLn: segLn });
      }
    }
    return merged;
  }
  function graphSegments(analysis) {
    const graph = analysis.graph;
    if (!graph || !Array.isArray(graph.times) || graph.times.length < 8) return null;
    const rate = analysis.mods.rate || 1;
    const series = graphLocalSeries(graph, analysis.start, analysis.end, rate);
    if (series.length < 8) return null;
    const values = series.map((p) => p.v);
    const mean = values.reduce((sum, v) => sum + v, 0) / values.length;
    const variance = values.reduce((sum, v) => sum + (v - mean) ** 2, 0) / values.length;
    const delta = Math.max(0.3, Math.min(1, Math.sqrt(variance) * 0.22));
    const minMs = Math.min(Number(APP.segmentMinMs) || 1500, 1500);
    let ranges = findSeriesSegments(series, delta, minMs, 250);
    const noteTimes = graph.times.map((t) => t * rate);
    snapBoundaries(ranges, noteTimes, 350);
    ranges = mergeShortSegments(ranges, minMs, delta);
    ranges = mergeSimilarSegments(ranges, delta, Number(APP.segmentMaxMs) || 32e3, analysis);
    ranges = splitByLnRatio(ranges, analysis);
    if (!ranges.length) return null;
    ranges[0].from = analysis.start;
    ranges[ranges.length - 1].to = analysis.end;
    for (let i = 1; i < ranges.length; i += 1) {
      ranges[i].from = ranges[i - 1].to;
    }
    return finalizeSegments(analysis, ranges);
  }
  var LN_SPLIT_BIN_MS = 1e3;
  var LN_SPLIT_MIN_MS = 2500;
  function splitByLnRatio(ranges, analysis) {
    const lnDelta = Number(APP.segmentMergeLnDelta) || 0.25;
    const out = [];
    const stack = ranges.map((seg) => ({ ...seg }));
    while (stack.length) {
      const cur = stack.pop();
      if (cur.to - cur.from < LN_SPLIT_MIN_MS * 2) {
        out.push(cur);
        continue;
      }
      const bins = [];
      for (let t = cur.from; t + LN_SPLIT_BIN_MS <= cur.to; t += LN_SPLIT_BIN_MS) {
        bins.push({ t, r: lnRatioOf(analysis, t, t + LN_SPLIT_BIN_MS) });
      }
      let best = null;
      for (let i = 1; i < bins.length; i += 1) {
        const jump = Math.abs(bins[i].r - bins[i - 1].r);
        const pos = bins[i].t;
        if (jump <= lnDelta) continue;
        if (pos - cur.from < LN_SPLIT_MIN_MS || cur.to - pos < LN_SPLIT_MIN_MS) continue;
        if (!best || jump > best.jump) best = { pos, jump };
      }
      if (!best) {
        out.push(cur);
        continue;
      }
      stack.push({ ...cur, from: best.pos });
      stack.push({ ...cur, to: best.pos });
    }
    return out.sort((a, b) => a.from - b.from);
  }
  function computeSegments(analysis) {
    if (APP.segmentationEnabled === false) return null;
    try {
      const viaGraph = graphSegments(analysis);
      if (viaGraph && viaGraph.length) return viaGraph;
    } catch (error) {
      console.warn("[ManiaLiveDan] graph segmentation failed", error);
    }
    return barSegments(analysis);
  }

  // engine/livedan/js/app/vibro.js
  var MAX_GAP_MS = 100;
  var MIN_COL_NPS = 10;
  var MIN_ALONE_RATIO = 0.4;
  var MIN_SPAN_MS = 1e3;
  var MIN_SEG_SHARE = 0.45;
  var MIN_NOTES = 24;
  function extractNotes(parser) {
    const data = parser.getParsedData();
    const starts = data.noteStarts || [];
    const cols = data.columns || [];
    const notes = [];
    for (let i = 0; i < starts.length; i += 1) {
      const t = Number(starts[i]);
      if (!Number.isFinite(t)) continue;
      notes.push({ t, c: Number(cols[i]) });
    }
    notes.sort((a, b) => a.t - b.t);
    return notes;
  }
  function median2(values) {
    if (!values.length) return Number.POSITIVE_INFINITY;
    const sorted = [...values].sort((a, b) => a - b);
    return sorted[Math.floor(sorted.length / 2)];
  }
  function findVibroRuns(notes) {
    const runs = [];
    if (!Array.isArray(notes) || notes.length < MIN_NOTES) return runs;
    const perTime = /* @__PURE__ */ new Map();
    for (const n of notes) perTime.set(n.t, (perTime.get(n.t) || 0) + 1);
    const byCol = /* @__PURE__ */ new Map();
    for (const n of notes) {
      if (!byCol.has(n.c)) byCol.set(n.c, []);
      byCol.get(n.c).push(n.t);
    }
    for (const [col, times] of byCol) {
      if (times.length < 8) continue;
      let runStart = 0;
      for (let i = 1; i <= times.length; i += 1) {
        const gap = i < times.length ? times[i] - times[i - 1] : Number.POSITIVE_INFINITY;
        if (gap <= MAX_GAP_MS) continue;
        const run = times.slice(runStart, i);
        runStart = i;
        if (run.length < 8) continue;
        const spanMs = run[run.length - 1] - run[0];
        if (spanMs < MIN_SPAN_MS) continue;
        const nps = (run.length - 1) / spanMs * 1e3;
        const gaps = [];
        for (let k = 1; k < run.length; k += 1) gaps.push(run[k] - run[k - 1]);
        const gapMedian = median2(gaps);
        const alone = run.filter((t) => (perTime.get(t) || 0) === 1).length;
        const aloneRatio = alone / run.length;
        if (nps < MIN_COL_NPS || gapMedian > MAX_GAP_MS || aloneRatio < MIN_ALONE_RATIO) continue;
        runs.push({
          col,
          from: run[0],
          to: run[run.length - 1],
          notes: run.length,
          nps,
          gapMedian,
          aloneRatio
        });
      }
    }
    return runs;
  }
  function applyVibroToSegments(segments, notes) {
    if (!Array.isArray(segments) || !segments.length || !notes || !notes.length) return 0;
    const runs = findVibroRuns(notes);
    let count = 0;
    for (const seg of segments) {
      const inside = runs.filter((r) => r.to >= seg.from && r.from <= seg.to);
      const total = notes.filter((n) => n.t >= seg.from && n.t < seg.to).length;
      let vibroNotes = 0;
      for (const run of inside) {
        const overlap = Math.max(0, Math.min(run.to, seg.to) - Math.max(run.from, seg.from));
        const span = Math.max(1, run.to - run.from);
        vibroNotes += run.notes * (overlap / span);
      }
      const share = total > 0 ? Math.min(1, vibroNotes / total) : 0;
      const best = inside.sort((a, b) => b.nps - a.nps)[0] || null;
      seg.vibro = Boolean(best) && share >= MIN_SEG_SHARE;
      seg.vibroInfo = best ? { share, maxColNps: best.nps, gapMedian: best.gapMedian, aloneRatio: best.aloneRatio, spanMs: best.to - best.from } : { share: 0, maxColNps: 0, gapMedian: Infinity, aloneRatio: 0, spanMs: 0 };
      if (seg.vibro) count += 1;
    }
    return count;
  }

  // engine/live.js
  function indexRows(text) {
    const pos = text.indexOf("[HitObjects]");
    if (pos < 0) return;
    const head = text.slice(0, pos) + "[HitObjects]\n";
    const rows = [], starts = [], ends = [];
    let end = -Infinity;
    for (const line of text.slice(pos + 12).split(/\r?\n/)) {
      if (!line.trim()) continue;
      const fields = line.split(",");
      const t = Number(fields[2]);
      if (!Number.isFinite(t) || t < starts[starts.length - 1]) return;
      end = Math.max(end, t, Number(fields[3]) & 128 ? parseInt(fields[5], 10) : t);
      starts.push(t);
      ends.push(end);
      rows.push(line);
    }
    function bound(data, t, equal) {
      let lo = 0, hi = data.length;
      while (lo < hi) {
        const i = lo + hi >>> 1;
        if (data[i] < t || equal && data[i] === t) lo = i + 1;
        else hi = i;
      }
      return lo;
    }
    return (a, b) => head + rows.slice(bound(ends, a, false), bound(starts, b, true)).join("\n");
  }
  function fixedWindows(a) {
    const out = [];
    for (let from = a.start; from < a.end; from += APP.stepMs) {
      const to = Math.min(from + APP.stepMs, a.end);
      const sampleEnd = from + APP.futureMs;
      const s = estimateRange(a, sampleEnd - APP.windowMs, sampleEnd);
      const rcLabel = s.rc > 0 ? formatRc(s.rc, a.keys, APP.extendedRange) : "";
      const lnLabel = resolveLnLabel(s.ln, a.keys, APP.extendedRange, s.ln > 0).label;
      out.push({ ...s, from, to, rcLabel, lnLabel });
    }
    return out;
  }
  function live(text, rate, options) {
    const parser = new OsuFileParser2(text);
    parser.process();
    const rc = calculate2(text, rate, null, null, { withMeta: true, withGraph: true }, parser);
    if (!rc?.graph) throw Error("No RC graph");
    const ln = calculateLN2(text, rate, null, null, {}, parser);
    const data = parser.getParsedData();
    const notes = extractNotes(parser);
    const start = notes[0].t;
    let end = notes[notes.length - 1].t;
    for (const t of data.noteEnds) if (t > end) end = t;
    if (end <= start) throw Error("Empty duration");
    const rcFactor = rc.totalNotes > 0 ? rc.totalNotes / (rc.totalNotes + 60) : 1;
    const lnFactor = ln?.totalNotes > 0 ? ln.totalNotes / (ln.totalNotes + 60) : rcFactor;
    const analysis = {
      text,
      sliceInput: indexRows(text),
      mods: { rate, odFlag: null, cvtFlag: null },
      keys: rc.columnCount,
      start,
      end,
      rcFactor,
      lnFactor,
      graph: rc.graph
    };
    const segments = options.fixed ? fixedWindows(analysis) : computeSegments(analysis);
    if (options.vibro !== false) applyVibroToSegments(segments, notes);
    const whole = resolveLnLabel(ln?.star, rc.columnCount, APP.extendedRange, ln?.star > 0).label;
    return segments.map((s) => {
      const lnLabel = s.vibro ? "" : s.lnLabel || (whole ? "\u2014" : "");
      return [
        s.from,
        s.to,
        s.rc || 0,
        s.ln || 0,
        s.rcLabel,
        lnLabel,
        s.vibro ? 1 : 0,
        s.notes
      ].join("	");
    }).join("\n");
  }

  // build/mma/ManiaMapAnalyser by Leo_Black/config.js
  var APP_CONFIG = { vibroKeywords: ["vibro"] };

  // build/mma/ManiaMapAnalyser by Leo_Black/js/patterns/chartVibro.js
  function detectVibroFromMetadata(metaData) {
    const keywords = Array.isArray(APP_CONFIG.vibroKeywords) ? APP_CONFIG.vibroKeywords : [];
    if (keywords.length === 0 || !metaData || typeof metaData !== "object") return false;
    const haystack = `${metaData.Title ?? metaData.title ?? ""}
${metaData.Version ?? metaData.version ?? ""}`.toLowerCase();
    if (!haystack.trim()) return false;
    return keywords.some((keyword) => {
      const needle = String(keyword ?? "").toLowerCase();
      return needle.length > 0 && haystack.includes(needle);
    });
  }
  function pickNumber(obj, keys) {
    if (!obj || typeof obj !== "object") {
      return null;
    }
    for (const key of keys) {
      const value = Number(obj[key]);
      if (Number.isFinite(value)) {
        return value;
      }
    }
    return null;
  }
  function detectVibro(values, threshold) {
    const overall = pickNumber(values, ["Overall", "overall"]);
    const jackSpeed = pickNumber(values, ["JackSpeed", "Jackspeed", "jackSpeed", "jackspeed"]);
    if (!Number.isFinite(overall) || overall <= 0 || !Number.isFinite(jackSpeed)) {
      return false;
    }
    return jackSpeed / overall >= threshold;
  }

  // engine/entry.js
  if (!globalThis.console) globalThis.console = { warn() {
  } };
  var methods = {
    Mixed: runMixedEstimatorFromText,
    Sunny: runSunnyEstimatorFromText,
    Azusa: runAzusaEstimatorFromText,
    Roxy: runRoxyEstimatorFromText,
    Daniel: runDanielEstimatorFromText,
    XDC1: runXdc1EstimatorFromText,
    Polaris: runPolarisEstimatorFromText,
    Proj7k: runProj7kEstimatorFromText,
    SunnyWindow: runSunnyWindowEstimatorFromText
  };
  function patterns(report) {
    const groups = /* @__PURE__ */ new Map();
    for (const c of report.Clusters) {
      if (!groups.has(c.Pattern)) groups.set(c.Pattern, { amount: 0, types: /* @__PURE__ */ new Map() });
      const g = groups.get(c.Pattern);
      g.amount += c.Amount;
      for (const [type, fraction] of c.SpecificTypes)
        g.types.set(type, (g.types.get(type) || 0) + fraction * c.Amount);
    }
    const top = Array.from(groups).sort((a, b) => b[1].amount - a[1].amount).slice(0, 5);
    const largest = Math.max(1, ...top.map(([, g]) => g.amount));
    const lines = [report.ModeTag + "  \xB7  " + (report.Category === "Uncategorised" ? "\u672A\u5206\u7C7B" : report.Category)];
    for (const [name, g] of top) {
      const types = Array.from(g.types).sort((a, b) => b[1] - a[1]);
      const sub = types.length ? " \xB7 " + types[0][0] : "";
      lines.push(name + sub + "|" + (100 * g.amount / largest).toFixed(1));
    }
    return lines.join("\n");
  }
  function patternFields(text) {
    try {
      const { report } = analyzePatternFromText(text);
      return [patterns(report), report.SVAmount >= PATTERNS_CONFIG.SV_AMOUNT_THRESHOLD ? 1 : 0];
    } catch {
      return ["\u952E\u578B\u672A\u8BC6\u522B", 0];
    }
  }
  function taggedVibro(meta) {
    if (!meta) return false;
    const negative = /(?:\b(?:no|non|not|without)|[无無非])[\s_-]*vibro/i;
    const level = meta.Version ?? meta.version ?? "";
    if (negative.test(level)) return false;
    if (detectVibroFromMetadata({ Version: level })) return true;
    const title = meta.Title ?? meta.title ?? "";
    return !negative.test(title) && detectVibroFromMetadata({ Title: title });
  }
  globalThis.insight = function(text, name, rate, featureJSON, includePatterns) {
    if (name === "#live") return live(text, rate, JSON.parse(featureJSON));
    if (name === "#patterns") return patternFields(text).join("	");
    const parser = new OsuFileParser(text);
    parser.process();
    const opts = { speedRate: rate, withGraph: false };
    const f = JSON.parse(featureJSON);
    if (f.msd && f.seconds > 300) {
      const [Overall, Stream, Jumpstream, Handstream, Stamina, JackSpeed, Chordjack, Technical] = f.msd;
      opts.marathonCorrection = { durationS: f.seconds, ettValues: { Overall, Stream, Jumpstream, Handstream, Stamina, JackSpeed, Chordjack, Technical } };
    }
    const base = f.reuse?.base ?? runSunnyEstimatorFromText(text, { ...opts, withGraph: !f.menu }, parser);
    if (name === "#profile") {
      const [details2, sv2] = includePatterns ? patternFields(text) : ["", 0];
      return [displayProfile(base, parser, rate), details2, sv2].join("	");
    }
    let comp = null;
    if (Number.isFinite(f.comp)) {
      const { danIndex, variant } = parsePrediction(f.comp);
      comp = { numericDifficulty: Number(f.comp.toFixed(2)), estDiff: buildDisplayDifficulty(DAN_LABELS[danIndex], variant) };
    }
    let r = base, used = name;
    if (name === "Companella") {
      if (!comp) throw Error("Companella unavailable");
      r = comp;
    } else if (name !== "Sunny") {
      if (name === "Azusa") {
        opts.forceSunnyReferenceHo = true;
        if (f.daniel) opts.precomputedDanielResult = f.daniel;
      }
      if (["Mixed", "Polaris", "Proj7k", "SunnyWindow"].includes(name)) opts.precomputedSunnyResult = base;
      r = methods[name](text, opts, parser);
      if (name === "Mixed" && comp && r.mixedCompanellaPlan) r = applyCompanellaToMixedResult(r, comp);
      if (r.unsupported && name === "XDC1") {
        r = { unsupported: true, estDiff: r.estDiff.includes("below Alpha") ? "< Alpha low" : "\u8D85\u51FA\u4F30\u7B97\u8303\u56F4" };
      } else if (r.unsupported || !Number.isFinite(r.star) || /^Invalid/.test(r.estDiff)) {
        r = base;
        used = "Sunny";
      } else {
        used = r.companellaCapsule || r.actualEstimatorAlgorithm || name;
      }
    }
    let ln = f.reuse?.ln, composition = f.reuse?.composition || "";
    if (f.windowLN && base.lnRatio > 0 && !ln) {
      const full = runSunnyWindowEstimatorFromText(text, { ...opts, enableAnalyzeLN: !!f.composition, precomputedSunnyResult: base }, parser);
      ln = { estDiff: full.estDiff, lnStar: full.lnStar };
      if (full.typePercentageData) {
        const counts = Object.fromEntries(full.typePercentageData);
        if (counts.All > 0) composition = ["LN", "HB", "Mix", "RC"].map((k) => k + " " + (100 * counts[k] / counts.All).toFixed(1) + "%").join("   ");
      }
    }
    if (f.windowLN && f.composition && base.lnRatio === 0) composition = "RC 100%";
    const [details, sv] = includePatterns ? patternFields(text) : ["", 0];
    function pack(r2, used2, name2, curve2) {
      let label = r2.estDiff || "";
      if (used2 === "XDC1" && !r2.unsupported && base.lnRatio >= 0.15 && !label.includes("||") && base.estDiff.includes("||"))
        label += " || " + base.estDiff.split("||").pop().trim();
      let lnStar = 0;
      if (f.windowLN && base.lnRatio > 0) {
        const parts = ln.estDiff.split("||");
        if (!r2.unsupported && used2 !== "Proj7k" && (used2 !== "XDC1" || base.lnRatio >= 0.15))
          lnStar = ln.lnStar || 0;
        if (parts.length < 2 || parts[1].trim().startsWith("<")) lnStar = 0;
        if (parts.length > 1 && lnStar > 0)
          label = label.split("||")[0].trim() + " || " + parts.pop().trim();
      }
      if (f.windowLN && !lnStar && used2 !== "Proj7k") label = label.split("||")[0].trim();
      const star = name2 === "Daniel" || name2 === "Proj7k" && used2 === "Proj7k" ? r2.star : base.star;
      const vibro = taggedVibro(f.meta) || (r2.star ?? base.star) > 5 && detectVibro({ Overall: f.msd?.[0], JackSpeed: f.msd?.[5] }, 0.95);
      const numeric = Number.isFinite(r2.numericDifficulty) ? r2.numericDifficulty : rcLabelToNumeric(label.split("||")[0].trim());
      return [
        star,
        label.replace(/\s*\|\|\s*/g, " / "),
        used2,
        details,
        Number.isFinite(numeric) ? numeric : "NaN",
        curve2,
        lnStar,
        composition,
        vibro ? 1 : 0,
        sv
      ].join("	");
    }
    const curve = f.reuse || f.menu ? "" : displayProfile(base, parser, rate);
    const output = pack(r, used, name, curve);
    if (!f.cache) return output;
    const snapshot = f.reuse ? "" : JSON.stringify({ base: { ...base, graph: null }, ln, composition });
    return [output, snapshot, name === "Sunny" ? "" : pack(base, "Sunny", "Sunny", "")].join("");
  };
  function displayProfile(base, parser, rate) {
    const profile = Array(128).fill(0);
    if (base.graph) {
      const { times, values } = base.graph;
      const data = parser.getParsedData();
      let first = Infinity, last = -Infinity;
      for (let i = 0; i < data.noteStarts.length; i++) {
        first = Math.min(first, data.noteStarts[i]);
        last = Math.max(last, data.noteStarts[i], data.noteEnds[i] || 0);
      }
      for (let j = 0; j < times.length; j++) {
        const t = times[j] * rate;
        if (t < first - rate || t > last + rate || !Number.isFinite(values[j])) continue;
        const i = Math.min(127, Math.max(0, Math.floor((t - first) * 128 / Math.max(1, last - first))));
        profile[i] = Math.max(profile[i], values[j]);
      }
    }
    return profile.map((x) => x.toFixed(4)).join(",");
  }
})();
