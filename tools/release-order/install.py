"""Puts rebuilt lists into the app with what's needed to upgrade copies of the version they replace.
usage: install.py ID[:RULES]...   e.g. install.py all-in:ai_rules.json absolute:ab_rules.json
For each list: if ID.txt here differs from the app's, the app's current text gets its fingerprint
added to `previous` (so phones holding it upgrade), the new text replaces it, and rules for weeks
the upgrade file doesn't have yet are appended. A week that's already there keeps its key, so its
read mark stays."""
import sys,json,hashlib,os
A='../../app/src/main/assets/lists/'
for arg in sys.argv[1:]:
    lid,_,rules=arg.partition(':')
    new=open(lid+'.txt',encoding='utf-8').read(); old=open(A+lid+'.txt',encoding='utf-8').read()
    if new.rstrip()==old.rstrip(): print(lid,'unchanged'); continue
    u=json.load(open(A+lid+'.upgrade.json',encoding='utf-8'))
    fp=hashlib.sha256(old.rstrip().encode()).hexdigest()
    if fp not in u['previous']: u['previous'].append(fp)
    known={r['key'] for r in u['rules']}
    add=[r for r in json.load(open(rules)) if r['key'] not in known] if rules else []
    u['rules']+=add
    s='{\n "previous": ['+', '.join(json.dumps(p) for p in u['previous'])+'],\n "rules": [\n'+',\n'.join('  '+json.dumps(r,ensure_ascii=False) for r in u['rules'])+'\n ]\n}\n'
    open(A+lid+'.upgrade.json','w',encoding='utf-8').write(s)
    open(A+lid+'.txt','w',encoding='utf-8').write(new)
    print(lid,'installed,',len(add),'new rules')
