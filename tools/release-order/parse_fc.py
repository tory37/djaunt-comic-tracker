import re,html,os,sys
def fc(path):
    t=open(path,encoding='utf-8',errors='replace').read()
    t=re.sub(r'<script.*?</script>|<style.*?</style>','',t,flags=re.S)
    t=html.unescape(re.sub(r'<[^>]+>','\n',t))
    L=[l.strip() for l in t.split('\n') if l.strip()]
    out=[]
    for i in range(1,len(L)-1):
        if re.fullmatch(r'\d\d/\d\d/\d\d',L[i-1]) and not re.fullmatch(r'\d\d/\d\d/\d\d',L[i]) and re.fullmatch(r'\d\d/\d\d/\d\d',L[i+1]):
            m,d,y=L[i+1].split('/'); out.append((f'20{y}-{m}-{d}',L[i]))
    return out
# fill: weeks listed in argv[2:] from forecast files in argv[1]
d=sys.argv[1]; want=set(sys.argv[2:]); seen=set()
for fn in sorted(os.listdir(d)):
    for date,t in fc(os.path.join(d,fn)):
        if date in want and (date,t) not in seen: seen.add((date,t)); print(f'{date}\t{t}')
