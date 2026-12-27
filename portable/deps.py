"""Pin Shizuku artifacts, collect apksig (excluding SDK command-line tools)."""
import hashlib, sys, urllib.request
from pathlib import Path
from zipfile import ZipFile
deps={
    "api":"4def9bde498ef8626614c2fc5db9af4749c86f16f6c33e3f5658d35e70bab59b",
    "aidl":"33fe7191cdd69fcb66d649264f3b0c47acb2f3d6343afc05b98dbbff6f221963",
    "provider":"b0f18cd9812464ec171c53cac93a819fe411718a3965c311f01eb4de265381b3",
    "shared":"4659642c9339be0a26e9c65bb8648f7ad6d8f4a465f557993ccbc78802381635"
}
import io
cache=Path('build/shizuku')
cache.mkdir(parents=True,exist_ok=True)
with ZipFile(sys.argv[2],'w') as out:
    for dep,sha in deps.items():
        path=cache/(dep+'.aar')
        if not path.exists():
            url=f'https://repo.maven.apache.org/maven2/dev/rikka/shizuku/{dep}/13.1.5/{dep}-13.1.5.aar'
            with urllib.request.urlopen(url,timeout=25) as req:raw=req.read()
        else:raw=path.read_bytes()
        if hashlib.sha256(raw).hexdigest()!=sha:raise ValueError(dep+' SHA-256')
        if not path.exists():path.write_bytes(raw)
        with ZipFile(io.BytesIO(raw)) as aar, ZipFile(io.BytesIO(aar.read("classes.jar"))) as classes:
            for name in classes.namelist():
                if name.endswith('.class'):out.writestr(name,classes.read(name))
    with ZipFile(sys.argv[1]) as sdk:
        for name in sdk.namelist():
            if name.startswith("com/android/apksig/") and name.endswith(".class"):out.writestr(name,sdk.read(name))
