import json, os, gzip, struct, random
D='/home/claude/transport-office/src/main/resources/data/transport_office/'
def s16(s): b=s.encode('utf-8'); return struct.pack('>H',len(b))+b
TID={'byte':1,'int':3,'double':6,'string':8,'list':9,'compound':10}
def unwrap(i): return i[1] if isinstance(i,tuple) else i
def wp(t,v):
    if t=='int': return struct.pack('>i',v)
    if t=='byte': return struct.pack('>b',v)
    if t=='double': return struct.pack('>d',v)
    if t=='string': return s16(v)
    if t=='list':
        et,items=v; out=struct.pack('>bi',TID[et],len(items))
        for i in items: out+=wp(et,unwrap(i))
        return out
    if t=='compound':
        out=b''
        for k,(tt,vv) in v.items(): out+=struct.pack('>b',TID[tt])+s16(k)+wp(tt,vv)
        return out+b'\x00'
def C(**kw): return ('compound',kw)
def I(v): return ('int',v)
def S(v): return ('string',v)
def Dd(v): return ('double',v)
def B(v): return ('byte',v)
def L(et,items): return ('list',(et,items))
def nbt_bytes(root): return gzip.compress(struct.pack('>b',10)+s16('')+wp('compound',root))

class Tpl:
    def __init__(s,size):
        s.size=size; s.palette=[]; s.pidx={}; s.blocks={}; s.nbts={}; s.ents=[]
    def st(s,name,props):
        key=(name,tuple(sorted((props or {}).items())))
        if key not in s.pidx:
            s.pidx[key]=len(s.palette); e={'Name':S(name)}
            if props: e['Properties']=C(**{k:S(v) for k,v in props.items()})
            s.palette.append(C(**e))
        return s.pidx[key]
    def put(s,x,y,z,name,props=None,nbt=None):
        assert 0<=x<s.size[0] and 0<=y<s.size[1] and 0<=z<s.size[2],(x,y,z,name)
        s.blocks[(x,y,z)]=(name,props); 
        if nbt is not None: s.nbts[(x,y,z)]=nbt
    def clear(s,x,y,z): s.blocks.pop((x,y,z),None); s.nbts.pop((x,y,z),None)
    def entity(s,eid,x,y,z,extra=None):
        nb={'id':S(eid),'PersistenceRequired':B(1),'Pos':L('double',[Dd(x),Dd(y),Dd(z)])}
        if extra: nb.update(extra)
        s.ents.append(C(pos=L('double',[Dd(x),Dd(y),Dd(z)]),blockPos=L('int',[I(int(x)),I(int(y)),I(int(z))]),nbt=C(**nb)))
    def bytes(s):
        bl=[]
        for (x,y,z),(name,props) in sorted(s.blocks.items()):
            e={'pos':L('int',[I(x),I(y),I(z)]),'state':I(s.st(name,props))}
            if (x,y,z) in s.nbts: e['nbt']=s.nbts[(x,y,z)]
            bl.append(C(**e))
        return nbt_bytes(dict(DataVersion=I(3955),size=L('int',[I(v) for v in s.size]),palette=L('compound',s.palette),
                              blocks=L('compound',bl),entities=L('compound',s.ents)))

def stairs(f): return {'facing':f,'half':'bottom','shape':'straight','waterlogged':'false'}
def pane(ew): return {'east':str(ew).lower(),'west':str(ew).lower(),'north':str(not ew).lower(),'south':str(not ew).lower(),'waterlogged':'false'}
def post(): return {'east':'none','north':'none','south':'none','west':'none','up':'true','waterlogged':'false'}
FENCE0={'north':'false','south':'false','east':'false','west':'false','waterlogged':'false'}
OAK='minecraft:oak_planks'; SPR='minecraft:spruce_planks'; LOG='minecraft:spruce_log'; COB='minecraft:cobblestone'
def jigsaw(orient,name,target,pool,final):
    return ('minecraft:jigsaw',{'orientation':orient},C(id=S('minecraft:jigsaw'),name=S(name),target=S(target),pool=S(pool),
            final_state=S(final),joint=S('aligned'),selection_priority=I(0),placement_priority=I(0)))

F=3                     # ряд пола (цоколь ниже). Мир: ряд F лежит на уровне земли, пол приподнят на 1 блок
def Y(n): return F+n    # n=1 — первый ряд над полом

def house(nvill, seed):
    t=Tpl((15,12,10))
    X0,X1,Z0,Z1=1,13,1,8
    # --- цоколь (3 ряда вглубь) и пол
    for x in range(X0,X1+1):
        for z in range(Z0,Z1+1):
            for y in range(0,F+1): t.put(x,y,z,COB)
    # --- стены (L-образный план: тыловая полоса z1..5 + передний блок справа x7..13 z5..8; крыльцо x1..6 z6..8 открыто)
    wall=set()
    for x in range(1,14): wall.add((x,1))
    for z in range(1,9): wall.add((13,z))
    for x in range(7,14): wall.add((x,8))
    for z in range(5,9): wall.add((7,z))
    for x in range(1,8): wall.add((x,5))
    for z in range(1,6): wall.add((1,z))
    corners={(1,1),(13,1),(13,8),(7,8),(7,5),(1,5)}
    for (x,z) in wall:
        for n in range(1,5):
            t.put(x,Y(n),z,LOG,{'axis':'y'}) if (x,z) in corners else t.put(x,Y(n),z,OAK)
    # --- внутренние клетки
    INT=set((x,z) for x in range(2,13) for z in range(2,5))
    INT|=set((x,z) for x in range(8,13) for z in (5,6,7))
    # потолок 1 этажа = пол чердака (ряд n=4), люк для лестницы
    for (x,z) in INT: t.put(x,Y(4),z,OAK)
    t.clear(2,Y(4),4)
    # потолок крыльца
    for x in range(1,7):
        for z in range(6,9): t.put(x,Y(4),z,OAK)
    # --- фронтоны: низ спрус, выше дуб
    h={1:7,2:8,3:9,4:10,5:10,6:9,7:8,8:7}
    for xg in (1,13):
        for z in range(2,9):
            for y in range(8,h[z]+1):
                t.put(xg,y,z,SPR if y<=9 else OAK)
    # --- крыша (по всей длине x0..14, свесы)
    rows=[(0,7,'south'),(1,8,'south'),(2,9,'south'),(3,10,'south'),(4,11,'south'),
          (5,11,'north'),(6,10,'north'),(7,9,'north'),(8,8,'north'),(9,7,'north')]
    for x in range(0,15):
        for (z,y,f) in rows: t.put(x,y,z,'minecraft:cobblestone_stairs',stairs(f))
    # --- крыльцо: стойки (тонкие), ступени
    for n in (1,2,3):
        t.put(1,Y(n),8,'minecraft:cobblestone_wall',post())
        t.put(6,Y(n),8,'minecraft:cobblestone_wall',post())
    for x in range(3,7): t.put(x,F,9,'minecraft:cobblestone_stairs',stairs('north'))
    for z in range(6,9): t.put(0,F,z,'minecraft:cobblestone_stairs',stairs('east'))
    # --- двустворчатая дверь на крыльцо (стена z=5), справа от двери фонарь
    for x in (4,5):
        t.clear(x,Y(1),5); t.clear(x,Y(2),5)
    for x,hinge in ((4,'right'),(5,'left')):
        t.put(x,Y(1),5,'minecraft:spruce_door',{'facing':'south','half':'lower','hinge':hinge,'open':'false','powered':'false'})
        t.put(x,Y(2),5,'minecraft:spruce_door',{'facing':'south','half':'upper','hinge':hinge,'open':'false','powered':'false'})
    t.put(6,Y(3),6,'minecraft:lantern',{'hanging':'true','waterlogged':'false'})
    # --- окна (ряды n=2,3; под ними ряд досок)
    def win_z(x,zs):
        for z in zs:
            for n in (2,3): t.put(x,Y(n),z,'minecraft:glass_pane',pane(False))
    def win_x(z,xs):
        for x in xs:
            for n in (2,3): t.put(x,Y(n),z,'minecraft:glass_pane',pane(True))
    win_x(1,(6,7,8))         # северная стена 3x2
    win_z(1,(2,3))           # западный торец 2x2 (лестница на чердак — у z=4)
    win_z(13,(3,4))          # восточный торец 2x2
    win_x(8,(9,10,11))       # передняя стена восточного блока 3x2
    # --- факелы
    for (x,z) in ((4,0),(10,0)): t.put(x,Y(3),z,'minecraft:wall_torch',{'facing':'north'})
    for (x,z) in ((8,9),(12,9)): t.put(x,Y(3),z,'minecraft:wall_torch',{'facing':'south'})
    t.put(5,Y(3),2,'minecraft:wall_torch',{'facing':'south'}); t.put(10,Y(3),2,'minecraft:wall_torch',{'facing':'south'})
    t.put(12,Y(3),6,'minecraft:wall_torch',{'facing':'west'})
    # --- первый этаж: кровати с промежутками, стол и рабочий блок не мешают проходу
    for fx in (3,7,11):
        t.put(fx,Y(1),2,'minecraft:yellow_bed',{'facing':'east','occupied':'false','part':'foot'})
        t.put(fx+1,Y(1),2,'minecraft:yellow_bed',{'facing':'east','occupied':'false','part':'head'})
    t.put(7,Y(1),4,'minecraft:barrier')                     # рабочий блок жителя (случайный, заменяется процессором)
    t.put(11,Y(1),4,'minecraft:spruce_fence',FENCE0); t.put(11,Y(2),4,'minecraft:spruce_pressure_plate',{'powered':'false'})
    t.put(12,Y(1),4,'minecraft:barrel',{'facing':'up','open':'false'})
    t.put(12,Y(1),7,'minecraft:barrel',{'facing':'up','open':'false'})
    for n in range(1,6): t.put(2,Y(n),4,'minecraft:ladder',{'facing':'east','waterlogged':'false'})   # лестница на чердак
    # --- чердак
    for z in range(3,7):
        for n in (5,6): t.put(12,Y(n)+0,z,'minecraft:bookshelf')   # y=8,9
    t.put(3,Y(5),3,'minecraft:barrel',{'facing':'up','open':'false'})
    t.put(3,Y(5),5,'minecraft:gray_concrete')                       # маркер второй бочки (50%)
    t.put(7,Y(5),4,'minecraft:torch')
    for (x,y,z) in [(4,10,4),(8,10,5),(10,9,3),(6,9,6),(9,9,5),(5,8,3),(11,9,4),(7,10,5),(3,9,5),(9,8,6)]:
        t.put(x,y,z,'minecraft:cobweb')
    # --- крыльцо: доска, сундук (рядом), стол, бочка
    t.put(2,Y(1),6,'transport_office:transport_board')
    t.put(3,Y(1),6,'minecraft:chest',{'facing':'south','type':'single','waterlogged':'false'})
    t.put(2,Y(1),8,'minecraft:spruce_fence',FENCE0); t.put(2,Y(2),8,'minecraft:spruce_pressure_plate',{'powered':'false'})
    t.put(1,Y(1),7,'minecraft:barrel',{'facing':'up','open':'false'})
    # --- выход к загону на востоке
    n,pr,nb=jigsaw('east_up','transport_office:house_slot','transport_office:pen_slot','transport_office:depot/pens','minecraft:air')
    t.put(14,F,5,n,pr,nb)
    # --- жители
    for (x,y,z) in [(5.5,Y(1),3.5),(9.5,Y(1),3.5),(3.5,Y(1),3.5)][:nvill]:
        t.entity('minecraft:villager',x,y,z,{'VillagerData':C(level=I(1),profession=S('minecraft:none'),type=S('minecraft:plains'))})
    return t

def pen(variant):
    t=Tpl((7,4,7))
    for x in range(7):
        for z in range(7):
            t.put(x,0,z,'minecraft:dirt'); t.put(x,1,z,'minecraft:grass_block',{'snowy':'false'})
    ring=set()
    for i in range(7): ring.update({(i,0),(i,6),(0,i),(6,i)})
    ring.discard((0,3))
    def fence(x,z):
        n=(x,z-1) in ring or (x,z-1)==(0,3); s=(x,z+1) in ring or (x,z+1)==(0,3)
        return {'north':str(n).lower(),'south':str(s).lower(),'east':str((x+1,z) in ring).lower(),'west':str((x-1,z) in ring).lower(),'waterlogged':'false'}
    for (x,z) in ring: t.put(x,2,z,'minecraft:oak_fence',fence(x,z))
    n,pr,nb=jigsaw('west_up','transport_office:pen_slot','transport_office:house_slot','minecraft:empty',
                   'minecraft:oak_fence_gate[facing=west,in_wall=false,open=false,powered=false]')
    t.put(0,2,3,n,pr,nb)
    t.put(5,2,1,'minecraft:hay_block',{'axis':'x'}); t.put(5,2,5,'minecraft:hay_block',{'axis':'x'})
    animals=[['cow','cow','sheep'],['sheep','sheep','sheep','pig'],['pig','pig','chicken','chicken','chicken'],['cow','sheep','pig','chicken']][variant]
    for a,(x,y,z) in zip(animals,[(2.5,2.0,2.5),(3.5,2.0,4.5),(4.5,2.0,2.5),(2.5,2.0,4.5),(3.5,2.0,3.5)]): t.entity('minecraft:'+a,x,y,z)
    return t

if __name__=='__main__':
    os.makedirs(D+'structure/depot',exist_ok=True)
    for n in (1,2,3): open(D+'structure/depot/house_%d.nbt'%n,'wb').write(house(n,100+n).bytes())
    for v in range(4): open(D+'structure/depot/pen_%d.nbt'%(v+1),'wb').write(pen(v).bytes())
    # структура: пол на 1 блок выше земли (ряд F=3 лежит на уровне земли), без «впечатывания»
    st=json.load(open(D+'worldgen/structure/depot.json'))
    st['start_height']={'absolute':-F}; st['terrain_adaptation']='none'
    json.dump(st,open(D+'worldgen/structure/depot.json','w'),indent=1)
    # карта сверху и разрез для проверки
    h=house(1,1)
    sym={'minecraft:cobblestone':'#','minecraft:oak_planks':'o','minecraft:spruce_log':'L','minecraft:glass_pane':'=','minecraft:spruce_door':'D',
         'minecraft:yellow_bed':'b','minecraft:barrier':'W','minecraft:ladder':'H','minecraft:chest':'C','transport_office:transport_board':'B',
         'minecraft:barrel':'u','minecraft:spruce_fence':'t','minecraft:cobblestone_wall':'|','minecraft:lantern':'l','minecraft:wall_torch':'i',
         'minecraft:cobblestone_stairs':'s','minecraft:bookshelf':'k','minecraft:cobweb':'w','minecraft:torch':'i','minecraft:gray_concrete':'g','minecraft:jigsaw':'J','minecraft:spruce_pressure_plate':'_','minecraft:spruce_planks':'p'}
    for yy in (Y(1),Y(2),Y(4),Y(5)):
        print('--- слой y=%d (n=%d)'%(yy,yy-F))
        for z in range(10):
            print(''.join(sym.get(h.blocks.get((x,yy,z),('',0))[0],'.') if (x,yy,z) in h.blocks else '.' for x in range(15)))
