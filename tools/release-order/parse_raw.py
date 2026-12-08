import re,html,os,sys
def entries(path):
    t=open(path,encoding='utf-8',errors='replace').read()
    t=re.sub(r'<script.*?</script>|<style.*?</style>','',t,flags=re.S)
    t=html.unescape(re.sub(r'<[^>]+>','\n',t))
    L=[l.strip() for l in t.split('\n') if l.strip()]
    hdr=[i for i,l in enumerate(L) if l.startswith('ComicList: DC Comics')]
    i=hdr[-1]+1; out=[]
    while i<len(L):
        l=L[i]
        if l in('Merchandise',) or l.startswith('Share') or l.startswith('Related') : break
        if i+1<len(L) and L[i+1].startswith(','): out.append(l); i+=2; continue
        i+=1
    return out
if __name__=='__main__':
    d=sys.argv[1]
    with open('weeks.tsv','w') as f:
        for fn in sorted(os.listdir(d)):
            if fn.endswith('.html'):
                for e in entries(os.path.join(d,fn)): f.write(fn[:-5]+'\t'+e+'\n')
