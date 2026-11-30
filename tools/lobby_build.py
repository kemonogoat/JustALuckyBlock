import sys, gzip, math, json; sys.path.insert(0,sys.argv[1]); import nbt  # argv[1] = carpeta con nbt.py (tools/)
W, OUT = sys.argv[2], sys.argv[3]
RAW = "--raw" in sys.argv   # tal cual está en el mundo (cambios hechos a mano): sin rehacer cúpula, cristales ni tapas
X0,X1,Y0,Y1,Z0,Z1 = -16,16,99,126,-16,16
TOP, R = 113, 12.45
bl, bes = nbt.blocks(W, X0,X1,Y0,Y1,Z0,Z1)
AIR=("minecraft:air",{})
world={}
for x in range(X0,X1+1):
    for y in range(Y0,Y1+1):
        for z in range(Z0,Z1+1):
            b=bl.get((x,y,z),AIR)
            if not RAW and y>TOP and b[0].endswith("glass"): b=AIR          # la cúpula vieja se rehace
            world[(x,y,z)]=b
if not RAW:
    # los paneles flotantes de colores de una versión anterior se quitan (los blancos son decoración puesta a mano)
    for (x,y,z),b in list(world.items()):
        if y>TOP and b[0].endswith("stained_glass_pane") and not b[0].endswith("white_stained_glass_pane") and \
           all(world.get((x+dx,y+dy,z+dz),AIR)==AIR for dx,dy,dz in ((1,0,0),(-1,0,0),(0,1,0),(0,-1,0),(0,0,1),(0,0,-1))):
            world[(x,y,z)]=AIR
    # cúpula: cáscara fina de una esfera perfecta (centro 0,TOP,0), sin huecos
    def inside(x,y,z): return x*x+(y-TOP)**2+z*z <= R*R
    shell=set()
    for x in range(X0,X1+1):
        for z in range(Z0,Z1+1):
            for y in range(TOP+1,Y1+1):
                if inside(x,y,z) and any(not inside(x+dx,y+dy,z+dz) for dx,dy,dz in ((1,0,0),(-1,0,0),(0,1,0),(0,-1,0),(0,0,1),(0,0,-1))):
                    shell.add((x,y,z))
    for p in shell: world[p]=("minecraft:glass",{})
    # las cadenas de las lámparas llegan hasta la cúpula nueva
    for (x,y,z),b in list(world.items()):
        if b[0]=="minecraft:chain" and world.get((x,y+1,z),AIR)==AIR:
            yy=y+1
            while yy<=Y1 and (x,yy,z) not in shell: world[(x,yy,z)]=("minecraft:chain",{"axis":"y","waterlogged":"false"}); yy+=1
    # paneles de cristal flotando: posiciones al azar dentro de la cúpula, sin tocarse ni tocar nada, colores variados
    import random
    rnd=random.Random(20261128)
    cols=["red","orange","yellow","lime","green","cyan","light_blue","blue","purple","magenta","pink","brown"]
    def free(p,extra):
        x,y,z=p
        for dx in (-1,0,1):
            for dy in (-1,0,1):
                for dz in (-1,0,1):
                    q=(x+dx,y+dy,z+dz)
                    if world.get(q,AIR)!=AIR or (q in extra and q!=p): return False
        return True
    panes={}
    fixed=[p for p,b in world.items() if p[1]>TOP and b[0].endswith("stained_glass_pane")]
    tries=0
    while len(panes)<130 and tries<60000:
        tries+=1
        y=rnd.randint(TOP+2,TOP+10)
        hr=math.sqrt(max(0,R*R-(y-TOP)**2))-2.2
        if hr<1: continue
        a_=rnd.random()*math.pi*2; rr=math.sqrt(rnd.random())*hr
        p=(round(math.cos(a_)*rr),y,round(math.sin(a_)*rr))
        if p in panes or not free(p,panes): continue
        if any(abs(q[0]-p[0])<=1 and abs(q[2]-p[2])<=1 for q in list(panes)+fixed): continue   # nunca uno encima de otro
        panes[p]=rnd.choice(cols)
    for p,c in panes.items():
        ns=rnd.random()<0.5   # lámina plana en una de las dos direcciones
        world[p]=("minecraft:%s_stained_glass_pane"%c,{"north":str(ns).lower(),"south":str(ns).lower(),"east":str(not ns).lower(),"west":str(not ns).lower(),"waterlogged":"false"})
    print("cúpula:",len(shell),"cristales flotantes:",len(panes))
# botones de opciones (muro este): bloque de comandos detrás del muro, tapado
OPT={(10,101,5):"luckyblock option length 1000",(10,103,5):"luckyblock option length 1600",(10,105,5):"luckyblock option length 2250",
     (10,102,-5):"luckyblock option race",(10,104,-5):"luckyblock option keepinv"}
extra_bes={}
for (bx,by,bz),cmd in OPT.items():
    if not world.get((bx,by,bz),AIR)[0].endswith("_button"): print("¡falta botón!",bx,by,bz); continue
    cx_,cy_,cz_=bx+2,by,bz
    for dx in (0,1):
        for dy in (-1,0,1):
            for dz in (-1,0,1):
                q=(cx_+dx,cy_+dy,cz_+dz)
                if not RAW and q!=(cx_,cy_,cz_) and q not in [(o[0]+2,o[1],o[2]) for o in OPT] and world.get(q,AIR)==AIR: world[q]=("minecraft:quartz_bricks",{})
    world[(cx_,cy_,cz_)]=("minecraft:command_block",{"conditional":"false","facing":"north"})
    extra_bes[(cx_,cy_,cz_)]=("c",{"id":(8,("str","minecraft:command_block")),"Command":(8,("str",cmd)),"TrackOutput":(1,("b",0)),
        "auto":(1,("b",0)),"powered":(1,("b",0)),"conditionMet":(1,("b",0)),"SuccessCount":(3,("i",0)),"UpdateLastExecution":(1,("b",1))})
    print("comando",(cx_,cy_,cz_),cmd)
# carteles: texto traducible, con brillo y encerados, según el comando del botón de al lado
cmds={}
for be in bes:
    b=nbt.py(be)
    if b.get("id")=="minecraft:command_block": cmds[(b["x"],b["y"],b["z"])]=b.get("Command","")
COL={1:"#B02E26",2:"#FED83D",3:"#80C71F",4:"#3AB3DA",5:"#8932B8",6:"#F9801D",7:"#169C9C",8:"#F38BAA"}
def label(cmd):
    p=cmd.split()
    if p[-1]=="start": return {"color":"#80C71F","translate":"sign.justaluckyblock.start"}
    if p[-1]=="regen": return {"color":"#F9801D","translate":"sign.justaluckyblock.regen"}
    if p[-1]=="clear": return {"color":"#FFFFFF","translate":"sign.justaluckyblock.clear"}
    k=int(p[-1]); return {"color":COL[k],"translate":"sign.justaluckyblock.player1" if k==1 else "sign.justaluckyblock.players","with":[] if k==1 else [k]}
newbes={}
for be in bes:
    tag=be[1]; b=nbt.py(be); pos=(b["x"],b["y"],b["z"])
    for key in ("x","y","z"): tag.pop(key,None)
    if b.get("id")=="minecraft:sign":
        near=[c for c in cmds if c[2]==pos[2] and abs(c[0]-pos[0])<=4 and 0<=pos[1]-c[1]<=2]
        if pos==(-11,104,0) or (not near and b["front_text"]["messages"][1]!='""'):
            msgs=[json.loads(m) if m.startswith("{") else m for m in b["front_text"]["messages"]]
            lines=['""', json.dumps({"color":"#3A2A10","translate":"sign.justaluckyblock.choose"}), json.dumps({"color":"#3A2A10","translate":"sign.justaluckyblock.choose2"}), '""'] if pos==(-11,104,0) else b["front_text"]["messages"]
        elif near:
            c=min(near,key=lambda c:abs(c[0]-pos[0])); lines=['""', json.dumps(label(cmds[c]),ensure_ascii=False), json.dumps({"text":"▼","color":"#FFFFFF"},ensure_ascii=False), '""']
        else: lines=b["front_text"]["messages"]
        ft=("c",{"messages":(9,("list",(8,[("str",l) for l in lines]))),"color":(8,("str","black")),"has_glowing_text":(1,("b",1))})
        tag["front_text"]=(10,ft); tag["is_waxed"]=(1,("b",1))
    newbes[pos]=be
# carteles que faltan: se copian en espejo (z -> -z) del botón simétrico
signed={}
for pos,be in newbes.items():
    if nbt.py(be).get("id")=="minecraft:sign":
        for c in cmds:
            if c[2]==pos[2] and abs(c[0]-pos[0])<=4 and 0<=pos[1]-c[1]<=2: signed[c]=pos
for c,cmd in cmds.items():
    if c in signed: continue
    mc=(c[0],c[1],-c[2])
    if mc not in signed: continue
    sp=signed[mc]; np_=(sp[0],sp[1],-sp[2])
    world[np_]=world[sp]
    lines=['""', json.dumps(label(cmd),ensure_ascii=False), json.dumps({"text":"▼","color":"#FFFFFF"},ensure_ascii=False), '""']
    ft=("c",{"messages":(9,("list",(8,[("str",l) for l in lines]))),"color":(8,("str","black")),"has_glowing_text":(1,("b",1))})
    newbes[np_]=("c",{"id":(8,("str","minecraft:sign")),"front_text":(10,ft),"is_waxed":(1,("b",1))})
    print("cartel añadido",np_,cmd)
newbes.update(extra_bes)
# plantilla
pal=[]; pidx={}
blocks=[]
for (x,y,z),(name,props) in sorted(world.items(), key=lambda kv:(kv[0][1],kv[0][2],kv[0][0])):
    key=(name,tuple(sorted(props.items())))
    if key not in pidx:
        pidx[key]=len(pal); e={"Name":(8,("str",name))}
        if props: e["Properties"]=(10,("c",{k:(8,("str",v)) for k,v in props.items()}))
        pal.append(("c",e))
    ent={"pos":(9,("list",(3,[("i",x-X0),("i",y-Y0),("i",z-Z0)]))),"state":(3,("i",pidx[key]))}
    if (x,y,z) in newbes and newbes[(x,y,z)][1] is not None and world[(x,y,z)]!=AIR: ent["nbt"]=(10,newbes[(x,y,z)])
    blocks.append(("c",ent))
root=("c",{"DataVersion":(3,("i",3955)),"size":(9,("list",(3,[("i",X1-X0+1),("i",Y1-Y0+1),("i",Z1-Z0+1)]))),
            "palette":(9,("list",(10,pal))),"blocks":(9,("list",(10,blocks))),"entities":(9,("list",(10,[])))})
open(OUT,"wb").write(gzip.compress(nbt.write(root)))
print("bloques:",len(blocks),"paleta:",len(pal),"imán:",[p for p,b in world.items() if b[0]=="minecraft:lodestone"],"encima:",world[(-6,102,0)],world[(-6,103,0)])
