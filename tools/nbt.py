import os
import struct, zlib, gzip, io
# ---- NBT mínimo (lectura/escritura) ----
class R:
    def __init__(s,b): s.b=b; s.p=0
    def take(s,n): v=s.b[s.p:s.p+n]; s.p+=n; return v
    def u(s,f,n): return struct.unpack(">"+f, s.take(n))[0]
def rstr(r): n=r.u("H",2); return r.take(n).decode("utf-8","replace")
def rpay(r,t):
    if t==1: return ("b",r.u("b",1))
    if t==2: return ("s",r.u("h",2))
    if t==3: return ("i",r.u("i",4))
    if t==4: return ("l",r.u("q",8))
    if t==5: return ("f",r.u("f",4))
    if t==6: return ("d",r.u("d",8))
    if t==7: n=r.u("i",4); return ("ba",r.take(n))
    if t==8: return ("str",rstr(r))
    if t==9:
        et=r.u("b",1); n=r.u("i",4); return ("list",(et,[rpay(r,et) for _ in range(n)]))
    if t==10:
        d={}
        while True:
            tt=r.u("b",1)
            if tt==0: break
            name=rstr(r); d[name]=(tt,rpay(r,tt))
        return ("c",d)
    if t==11: n=r.u("i",4); return ("ia",list(struct.unpack(">%di"%n,r.take(4*n))))
    if t==12: n=r.u("i",4); return ("la",list(struct.unpack(">%dq"%n,r.take(8*n))))
    raise Exception("tag %d"%t)
def read(b):
    r=R(b); t=r.u("b",1); rstr(r); return rpay(r,t)
# valores "simples": convierte a python
def py(v):
    k,x=v
    if k=="c": return {n:py(tv[1]) for n,tv in x.items()}
    if k=="list": return [py(e) for e in x[1]]
    return x
def wstr(s): b=s.encode(); return struct.pack(">H",len(b))+b
TID={"b":1,"s":2,"i":3,"l":4,"f":5,"d":6,"ba":7,"str":8,"list":9,"c":10,"ia":11,"la":12}
def wpay(v):
    k,x=v
    if k=="b": return struct.pack(">b",x)
    if k=="s": return struct.pack(">h",x)
    if k=="i": return struct.pack(">i",x)
    if k=="l": return struct.pack(">q",x)
    if k=="f": return struct.pack(">f",x)
    if k=="d": return struct.pack(">d",x)
    if k=="ba": return struct.pack(">i",len(x))+x
    if k=="str": return wstr(x)
    if k=="list":
        et,items=x; return struct.pack(">bi",et,len(items))+b"".join(wpay(i) for i in items)
    if k=="c":
        out=b""
        for n,(tt,tv) in x.items(): out+=struct.pack(">b",tt)+wstr(n)+wpay(tv)
        return out+b"\0"
    if k=="ia": return struct.pack(">i",len(x))+struct.pack(">%di"%len(x),*x)
    if k=="la": return struct.pack(">i",len(x))+struct.pack(">%dq"%len(x),*x)
def write(v): return struct.pack(">b",10)+wstr("")+wpay(v)
# ---- región ----
def chunk(path,cx,cz):
    if not os.path.exists(path): return None
    f=open(path,"rb").read(); i=4*((cx&31)+(cz&31)*32)
    off=int.from_bytes(f[i:i+3],"big")*4096
    if off==0: return None
    ln=struct.unpack(">I",f[off:off+4])[0]; comp=f[off+4]; data=f[off+5:off+4+ln]
    return read(zlib.decompress(data) if comp==2 else gzip.decompress(data))
def blocks(world, x0,x1,y0,y1,z0,z1):
    """devuelve {(x,y,z): (name, props)} y lista de block entities (raw tag) en la caja"""
    out={}; bes=[]
    for cx in range(x0>>4,(x1>>4)+1):
        for cz in range(z0>>4,(z1>>4)+1):
            c=chunk("%s/region/r.%d.%d.mca"%(world,cx>>5,cz>>5),cx,cz)
            if c is None: continue
            d=c[1]
            old="Level" in d   # formato viejo (1.17 y antes): Level/Sections con Palette y BlockStates
            if old: d=d["Level"][1][1]
            for sec in (d["Sections"] if old else d["sections"])[1][1][1]:
                sd=sec[1]; sy=sd["Y"][1][1]
                if old:
                    if "Palette" not in sd: continue
                    pal=py(sd["Palette"][1]); data=py(sd["BlockStates"][1]) if "BlockStates" in sd else None
                else:
                    if "block_states" not in sd: continue
                    bs=py(sd["block_states"][1]); pal=bs["palette"]; data=bs.get("data")
                bits=max(4,(len(pal)-1).bit_length()); per=64//bits
                for idx in range(4096):
                    if data is None: pi=0
                    else:
                        L=data[idx//per]&0xFFFFFFFFFFFFFFFF; pi=(L>>((idx%per)*bits))&((1<<bits)-1)
                    lx=idx&15; lz=(idx>>4)&15; ly=idx>>8
                    x=cx*16+lx; z=cz*16+lz; y=sy*16+ly
                    if not(x0<=x<=x1 and y0<=y<=y1 and z0<=z<=z1): continue
                    e=pal[pi]; out[(x,y,z)]=(e["Name"],e.get("Properties",{}))
            for be in d.get("TileEntities" if old else "block_entities",(9,("list",(10,[]))))[1][1][1]:
                b=be[1]; x,y,z=b["x"][1][1],b["y"][1][1],b["z"][1][1]
                if x0<=x<=x1 and y0<=y<=y1 and z0<=z<=z1: bes.append(be)
    return out,bes
