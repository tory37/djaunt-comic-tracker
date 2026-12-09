"""Puts rebuilt lists into the app with what's needed to upgrade copies of the version they replace.
usage: install.py ID[:RULES]...   e.g. install.py all-in:ai_rules.json absolute:ab_rules.json
For each list: if ID.txt here differs from the app's, the app's current text gets its fingerprint
added to `previous` (so phones holding it upgrade), the new text replaces it, and rules for weeks
the upgrade file doesn't have yet are appended, and rules for lines the new text drops are removed. A week that's already there keeps its key, so its
read mark stays."""
import sys,json,hashlib,os
sys.path.insert(0,'.')
from listlib import items,key_for
A='../../app/src/main/assets/lists/'
for arg in sys.argv[1:]:
    lid,_,rules=arg.partition(':')
    new=open(lid+'.txt',encoding='utf-8').read(); old=open(A+lid+'.txt',encoding='utf-8').read()
    if new.rstrip()==old.rstrip(): print(lid,'unchanged'); continue
    u=json.load(open(A+lid+'.upgrade.json',encoding='utf-8'))
    fp=hashlib.sha256(old.rstrip().encode()).hexdigest()
    if fp not in u['previous']: u['previous'].append(fp)
    # a line the current text has and the new one doesn't (a week whose issues were all left out) needs no
    # rule; rules for older versions' lines stay, as upgrades from those go through them
    gone={key_for(it['title']) for it in items(old)}-{key_for(it['title']) for it in items(new)}
    u['rules']=[r for r in u['rules'] if r['key'] not in gone]
    # rules built now replace older ones for the same line (its issues may have changed) and add the rest
    fresh={r['key']:r for r in json.load(open(rules))} if rules else {}
    changed=sum(1 for r in u['rules'] if r['key'] in fresh and r!=fresh[r['key']])
    known={r['key'] for r in u['rules']}
    u['rules']=[fresh.get(r['key'],r) for r in u['rules']]
    add=[r for k,r in fresh.items() if k not in known]
    u['rules']+=add
    s='{\n "previous": ['+', '.join(json.dumps(p) for p in u['previous'])+'],\n "rules": [\n'+',\n'.join('  '+json.dumps(r,ensure_ascii=False) for r in u['rules'])+'\n ]\n}\n'
    open(A+lid+'.upgrade.json','w',encoding='utf-8').write(s)
    open(A+lid+'.txt','w',encoding='utf-8').write(new)
    print(lid,'installed,',len(add),'new rules,',changed,'changed')
