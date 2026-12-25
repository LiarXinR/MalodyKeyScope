"""Bundle the offline chart adapter and ManiaLiveDan. Keep upstream untouched."""
import shutil, subprocess, tempfile
from pathlib import Path
root=Path(__file__).resolve().parents[1]
js=root/'build/mma/ManiaMapAnalyser by Leo_Black/js'
with tempfile.TemporaryDirectory(dir=root/'build') as folder:
    target=Path(folder)/'js'
    shutil.copytree(js,target,ignore=shutil.ignore_patterns('*.wasm','*.onnx','.git','node_modules'))
    # chartVibro imports only the keyword list from the desktop site config.
    (target.parent/'config.js').write_text('export const APP_CONFIG={vibroKeywords:["vibro"]};',encoding='utf8')
    # Android runs the model locally. Expose only the original pure label helpers,
    # without the browser ONNX loader and its dynamic imports.
    file=target/'estimator/companellaEstimator.js'
    source=file.read_text(encoding='utf8')
    file.write_text(source[:source.index('let ortNamespacePromise')]+
        source[source.index('function clamp('):source.index('}',source.index('function clamp('))+1]+'\n'+
        source[source.index('function parsePrediction('):source.index('export async function classifyCompanellaDifficulty')]+
        'export {parsePrediction, buildDisplayDifficulty, DAN_LABELS};\n',encoding='utf8')
    esbuild=root/'build/package/esbuild.exe'
    subprocess.run([str(esbuild) if esbuild.exists() else 'esbuild','engine/entry.js',
        '--alias:mma=./'+target.relative_to(root).as_posix(),'--bundle','--target=es2022','--charset=ascii',
        '--outfile=native/analysis.js'],cwd=root,check=True)
    out=root/'native/analysis.js'
    out.write_bytes(out.read_bytes().replace(target.parent.relative_to(root).as_posix().encode(),b'build/mma/ManiaMapAnalyser by Leo_Black'))
