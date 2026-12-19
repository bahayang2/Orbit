# Generate offline candidates and common continuations from McBopomofo source data.
import collections, pathlib, re, urllib.request, sys
root=pathlib.Path(__file__).resolve().parent.parent
data=pathlib.Path(sys.argv[1]) if len(sys.argv)>1 else root/'data'
data.mkdir(exist_ok=True)
def entries(name,remote):
    f=data/name
    if not f.exists():
        urllib.request.urlretrieve("https://raw.githubusercontent.com/openvanilla/McBopomofo/master/Source/Data/"+remote,f)
    with f.open(encoding='utf8') as src:
        for line in src:
            if not line.startswith('#') and line.strip(): yield line.split()
freq={c:int(n) for c,n in entries('freq.txt','phrase.occ')}
readings=set()
follow=collections.defaultdict(set)
def add(word,syllables):
    if not all('\u3400'<=c<='\u9fff' for c in word):return
    if len(word)>6 or len(word)!=len(syllables):return
    code=''.join(syllables)
    if not re.fullmatch('[ㄅ-ㄩ][ㄅ-ㄩˊˇˋ˙]*',code):return
    readings.add((code,word))
    if 2<=len(word)<=4 and freq.get(word,0)>1:follow[word[0]].add(word[1:])
for a in entries('base.txt','BPMFBase.txt'):add(a[0],a[1:2])
for a in entries('mappings.txt','BPMFMappings.txt'):add(a[0],a[1:])
def rank(w):return (-freq.get(w,0),len(w),w)
with (root/'asset/words.txt').open('w',encoding='utf8',newline='\n') as out:
    for code,word in sorted(readings,key=lambda t:(t[0][0],rank(t[1]),t[0])):
        print(code,word,file=out)
    for c,words in sorted(follow.items()):print(c,*sorted(words,key=lambda w:rank(c+w))[:24],file=out)
print(len(readings),'readings',len(follow),'continuation lists')
