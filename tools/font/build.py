"""Merge: hanzi + CJK punctuation from 975 Yuan SC, Latin/digits from Google Sans Flex (ROND=100). One family, 3 static TTFs."""
import sys,os,io,glob,math
from fontTools.ttLib import TTFont,newTable
from fontTools import subset
from fontTools.varLib import instancer
from fontTools.ttLib.scaleUpem import scale_upem
from fontTools.merge import Merger
from fontTools.pens.ttGlyphPen import TTGlyphPen
from fontTools.pens.transformPen import TransformPen
from fontTools.feaLib.builder import addOpenTypeFeaturesFromString
B=os.path.dirname(os.path.abspath(__file__))+'/'
GS=glob.glob(B+'dl/gsflex/*.ttf')[0]
FAMILY='GymLog Round'; VER='1.000'
S=1.02                       # digit/cap height 0.737 em, next to a 0.84 em hanzi face
ASC,DESC=950,-222            # 1.172 em, the same line box as the phone's current font; centred on the hanzi
SPACE={'Regular':226,'Medium':216,'Bold':200}
W={ # name: 975 weight, usWeightClass, GSF wght, wdth, opsz, tabular advance
 'Regular':(400,400,435,94,18,590),
 'Medium':(500,500,515,93,20,600),
 'Bold':(700,700,640,92,48,612),
}
PUNCT='–—…“”‘’·×−›‹+≈°½¼¾•≤≥±÷€£¥©®™'
LAT=sorted(set(range(0x20,0x7f))|set(range(0xa0,0x100))|set(map(ord,PUNCT)))
CJKP=''.join(map(chr,list(range(0x3000,0x3018))+list(range(0xff01,0xff5f))+list(range(0x2460,0x2474))))+'→←↑↓✓‰′″№￥￠￡〜℃'
EXTRA='喆喲囧奀孖捯攞焗熥燖瞭粿腒腘蠔跶蹓蹚啫啰喺嘅嘚嘢'
def subsetted(path,unis,feats):
    f=TTFont(path); o=subset.Options(); o.layout_features=feats; o.hinting=False; o.notdef_outline=True; o.glyph_names=True
    o.drop_tables+=['vhea','vmtx','VORG','BASE','DSIG','meta','gasp','FFTM']; o.name_IDs=['*']
    s=subset.Subsetter(o); s.populate(unicodes=unis); s.subset(f); return f
def reload(f):
    b=io.BytesIO(); f.save(b); b.seek(0); return TTFont(b)
def tnum_map(f):
    m={}
    t=f['GSUB'].table
    for fr in t.FeatureList.FeatureRecord:
        if fr.FeatureTag=='tnum':
            for li in fr.Feature.LookupListIndex:
                for st in t.LookupList.Lookup[li].SubTable: m.update(getattr(st,'ExtSubTable',st).mapping)
    return m
def shift(f,g,dx,adv):
    gl=f['glyf'][g]
    if gl.isComposite():
        for c in gl.components: c.x+=dx
    elif gl.numberOfContours>0: gl.coordinates.translate((dx,0))
    gl.recalcBounds(f['glyf']); f['hmtx'][g]=(adv,gl.xMin if gl.numberOfContours else 0)
def latin(wg,wd,op,T,sp):
    f=subsetted(GS,LAT,['kern','tnum','pnum','lnum','calt','ccmp','liga','locl','frac','numr','dnom','sups','subs','ordn','zero','mark','mkmk'])
    f=instancer.instantiateVariableFont(f,dict(wght=wg,ROND=100,opsz=op,wdth=wd,slnt=0,SPAC=0),inplace=False)
    for t in ('STAT','avar','fvar','HVAR','MVAR','gvar','VVAR','cvar'):
        if t in f: del f[t]
    # decompose composites so that single glyphs can be shifted safely
    from fontTools.pens.recordingPen import DecomposingRecordingPen
    gs=f.getGlyphSet()
    for n in f.getGlyphOrder():
        if f['glyf'][n].isComposite():
            p=TTGlyphPen(None); r=DecomposingRecordingPen(gs); gs[n].draw(r); r.replay(p); a=f['hmtx'][n][0]; f['glyf'][n]=p.glyph(); f['hmtx'][n]=(a,f['hmtx'][n][1])
    f=reload(f); scale_upem(f,round(1000*S)); f['head'].unitsPerEm=1000
    c=f.getBestCmap(); h=f['hmtx']
    for d,t in tnum_map(f).items():
        if d in [c[0x30+i] for i in range(10)]:
            gl=f['glyf'][t]; gl.recalcBounds(f['glyf']); w=gl.xMax-gl.xMin
            shift(f,t,round((T-w)/2)-gl.xMin,T)
    # the source tnum also swaps space and punctuation for wide versions; the app sets tnum on every style, so keep digits and the raised time colon
    ct=tnum_map(f)[c[0x3a]]; keep={c[0x30+i] for i in range(10)}|{k for k,v in tnum_map(f).items() if v==ct}; t=f['GSUB'].table
    gl=f['glyf'][ct]; gl.recalcBounds(f['glyf']); ca=h[c[0x3a]][0]+6; shift(f,ct,round((ca-gl.xMax+gl.xMin)/2)-gl.xMin,ca)
    for fr in t.FeatureList.FeatureRecord:
        if fr.FeatureTag=='tnum':
            for li in fr.Feature.LookupListIndex:
                for st in t.LookupList.Lookup[li].SubTable:
                    st=getattr(st,'ExtSubTable',st); st.mapping={k:v for k,v in st.mapping.items() if k in keep}
    h[c[0x20]]=(sp,0); h[c[0xa0]]=(sp,0)
    for u,(l,r) in {0x201c:(70,0),0x201d:(0,70),0x2018:(50,0),0x2019:(0,0)}.items(): shift(f,c[u],l,h[c[u]][0]+l+r)
    # ⌄ and ⌃ are in none of the sources: turn the rounded chevron
    g=c[0x203a]; gl=f['glyf'][g]; cx=(gl.xMin+gl.xMax)/2; cy=(gl.yMin+gl.yMax)/2; tall=gl.yMax-gl.yMin; adv=round(tall+110)
    for u,n,a in ((0x2304,'uni2304',-90),(0x2303,'uni2303',90)):
        ca,sa=round(math.cos(math.radians(a))),round(math.sin(math.radians(a)))
        p=TTGlyphPen(None); f.getGlyphSet()[g].draw(TransformPen(p,(ca,sa,-sa,ca,adv/2-(ca*cx-sa*cy),368-(sa*cx+ca*cy)))); q=p.glyph(); q.recalcBounds(f['glyf'])
        f.setGlyphOrder(f.getGlyphOrder()+[n]) if n not in f.getGlyphOrder() else None
        f['glyf'].glyphs[n]=q; f['glyf'].glyphOrder=f.getGlyphOrder(); h[n]=(adv,q.xMin)
        for t in f['cmap'].tables:
            if t.isUnicode() and t.format in (4,12): t.cmap[u]=n
    return reload(f)
OPEN='（「『《〈【〔〖［｛'; CLOSE='）」』》〉】〕〗］｝，。、．'; MID='：；！？'
def han(w):
    gb=open(B+'gb2312.txt').read(); app=open(B+'appchars.txt').read()
    U=(set(map(ord,gb+CJKP+EXTRA))|{ord(c) for c in app if ord(c)>0x7e})-set(LAT)
    f=subsetted(B+f'dl/yuan975/LXGW975YuanSC-{w}W.ttf',sorted(U),[])
    for t in ('GSUB','GPOS','GDEF'):
        if t in f: del f[t]
    f=reload(f); c=f.getBestCmap(); n=lambda s:' '.join(c[ord(x)] for x in s if ord(x) in c)
    addOpenTypeFeaturesFromString(f,f'''languagesystem DFLT dflt; languagesystem latn dflt; languagesystem hani dflt;
@O=[{n(OPEN)}]; @C=[{n(CLOSE)}]; @M=[{n(MID)}];
feature halt {{ pos @O <-500 0 -500 0>; pos @C <0 0 -500 0>; }} halt;
feature chws {{ pos @C' <0 0 -500 0> [@O @C @M]; pos @O @O' <-500 0 -500 0>; pos @M @O' <-250 0 -250 0>; }} chws;''')
    return f
def fix_scripts(f):
    # digits after a hanzi are shaped as script 'hani': give every script the full feature set
    for tag in ('GSUB','GPOS'):
        t=f[tag].table; ids=set()
        for sr in t.ScriptList.ScriptRecord:
            if sr.ScriptTag in ('DFLT','latn','hani') and sr.Script.DefaultLangSys: ids|=set(sr.Script.DefaultLangSys.FeatureIndex)
        ids=sorted(ids)
        for sr in t.ScriptList.ScriptRecord:
            sr.Script.LangSysRecord=[]; sr.Script.LangSysCount=0; sr.Script.DefaultLangSys.FeatureIndex=ids; sr.Script.DefaultLangSys.ReqFeatureIndex=0xFFFF
        print(tag,[s.ScriptTag for s in t.ScriptList.ScriptRecord],sorted({t.FeatureList.FeatureRecord[i].FeatureTag for i in ids}))
def add_hani(f):
    import copy
    for tag in ('GSUB','GPOS'):
        t=f[tag].table; have={s.ScriptTag:s for s in t.ScriptList.ScriptRecord}
        for need in ('DFLT','hani','kana','latn'):
            if need not in have:
                r=copy.deepcopy(have.get('latn') or have['DFLT']); r.ScriptTag=need; t.ScriptList.ScriptRecord.append(r)
        t.ScriptList.ScriptRecord.sort(key=lambda r:r.ScriptTag); t.ScriptList.ScriptCount=len(t.ScriptList.ScriptRecord)
def main(style):
    hw,cls,wg,wd,op,T=W[style]
    import tempfile,os
    a=latin(wg,wd,op,T,SPACE[style]); b=han(hw); ps=[]
    for i,x in enumerate((a,b)): p=f'{B}out/.{style}{i}.ttf'; x.save(p); ps.append(p)
    f=Merger().merge(ps); [os.remove(p) for p in ps]
    add_hani(f); fix_scripts(f)
    for t in ('GDEF',):
        if t in f and getattr(f[t].table,'Version',0)>0x00010002: f[t].table.Version=0x00010002; f[t].table.VarStore=None
    hh=f['hhea']; o=f['OS/2']; o.version=4
    hh.ascent,hh.descent,hh.lineGap=ASC,DESC,0; hh.caretSlopeRise,hh.caretSlopeRun,hh.caretOffset=1,0,0
    o.sTypoAscender,o.sTypoDescender,o.sTypoLineGap=ASC,DESC,0; o.usWinAscent,o.usWinDescent=1060,300
    o.usWeightClass=cls; o.usWidthClass=5; o.fsType=0; o.achVendID='NONE'; o.sCapHeight=737; o.sxHeight=520
    o.fsSelection=(1<<7)|(1<<5 if style=='Bold' else 0)|(1<<6 if style=='Regular' else 0); f['head'].macStyle=1 if style=='Bold' else 0
    f['head'].fontRevision=1.0; f['head'].flags=0b11
    o.recalcUnicodeRanges(f); o.ulCodePageRange1=(1<<0)|(1<<18); o.ulCodePageRange2=0; o.recalcAvgCharWidth(f)
    nm=newTable('name'); nm.names=[]; f['name']=nm
    ribbi=style in('Regular','Bold')
    cr=open(B+'copyright.txt').read().strip()
    N={0:cr,1:FAMILY if ribbi else f'{FAMILY} {style}',2:style if ribbi else 'Regular',3:f'{VER};{FAMILY.replace(" ","")}-{style}',4:f'{FAMILY} {style}',5:f'Version {VER}',6:f'{FAMILY.replace(" ","")}-{style}',
       10:'Modified and subset for private use in one app. Hanzi: 975 Yuan SC. Latin and digits: Google Sans Flex, rounded.',13:'This Font Software is licensed under the SIL Open Font License, Version 1.1.',14:'https://openfontlicense.org'}
    if not ribbi: N[16]=FAMILY; N[17]=style
    for k,v in N.items(): nm.setName(v,k,3,1,0x409)
    ps=f['post']; ps.formatType=3.0; ps.isFixedPitch=0; ps.italicAngle=0; ps.underlinePosition=-120; ps.underlineThickness=60
    for t in ('fpgm','prep','cvt ','gasp','DSIG','FFTM','STAT','meta'):
        if t in f: del f[t]
    p=f'{B}out/gymlog_round_{style.lower()}.ttf'; f.save(p)
    print(p,os.path.getsize(p),'glyphs',f['maxp'].numGlyphs)
main(sys.argv[1])
