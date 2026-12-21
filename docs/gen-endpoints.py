import os,re,sys,glob
root=sys.argv[1]
out=[]
for f in sorted(glob.glob(os.path.join(root,'src/main/java/**/*.java'),recursive=True)):
    s=open(f,encoding='utf-8').read()
    if '@RestController' not in s and '@Controller' not in s: continue
    cls=os.path.basename(f)[:-5]
    base=''
    m=re.search(r'@RequestMapping\(\s*(?:value\s*=\s*)?"([^"]*)"',s)
    if m: base=m.group(1)
    for mm in re.finditer(r'@(Get|Post|Put|Delete|Patch)Mapping(?:\(\s*(?:value\s*=\s*)?"([^"]*)"[^)]*\))?',s):
        out.append((base+(mm.group(2) or ''),mm.group(1).upper(),cls))
out.sort()
t="# REST Endpoints\n\nGenerated from the controllers in `src/main/java` by `docs/gen-endpoints.py`. Regenerate after an API change:\n\n```bash\npython3 docs/gen-endpoints.py . > docs/API_ENDPOINTS.md\n```\n\n| Method | Path | Controller |\n|---|---|---|\n"
for p,m,c in out: t+=f"| {m} | `{p or '/'}` | {c} |\n"
t+="\nActuator endpoints (`/actuator/health`, `/actuator/info`, `/actuator/metrics`) are exposed in addition. gRPC services are described in `grpc/`.\n"
print(t)
