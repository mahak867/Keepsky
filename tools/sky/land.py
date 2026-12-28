"""Satellite land for the web app's 3D sky, for one airport.

    python3 tools/sky/land.py LHR 51.4707 -0.4599 202504,202505,202506

Looks through the months given for the clearest Sentinel-2 days (public archive on AWS), joins them, and writes
web/public/sky/CODE-far.webp (220 km across), CODE-near.webp (52 km) and CODE-high.webp (heights). Then prints the line
for web/src/sky/scene/packs.ts. Needs numpy, scipy, pillow and rasterio. Sources and credits: docs/DATA-SOURCES.md."""
import sys, os, io, re, json, math, urllib.request, numpy as np, rasterio
from rasterio.vrt import WarpedVRT
from rasterio.enums import Resampling
from rasterio.transform import from_origin
from rasterio.warp import transform
from concurrent.futures import ThreadPoolExecutor
from PIL import Image
os.environ.update(GDAL_DISABLE_READDIR_ON_OPEN="EMPTY_DIR",CPL_VSIL_CURL_ALLOWED_EXTENSIONS=".tif")
CODE,LAT,LON=sys.argv[1],float(sys.argv[2]),float(sys.argv[3]); MONTHS=sys.argv[4].split(",")
R="https://sentinel-cogs.s3.us-west-2.amazonaws.com/"; P="sentinel-s2-l2a-cogs/"
O=os.path.join(os.path.dirname(os.path.abspath(__file__)),"../../web/public/sky/")
CRS=f"+proj=aeqd +lat_0={LAT} +lon_0={LON} +units=m +datum=WGS84"
get=lambda u: urllib.request.urlopen(u,timeout=40).read()
def tile(lat,lon):
    z=int((lon+180)//6)+1; band="CDEFGHJKLMNPQRSTUVWX"[int((lat+80)//8)]
    e,n=transform("EPSG:4326",f"EPSG:{(32600 if lat>=0 else 32700)+z}",[lon],[lat]); e,n=e[0],n[0]
    c=["ABCDEFGH","JKLMNPQR","STUVWXYZ"][(z-1)%3][int(e//1e5)-1]; r="ABCDEFGHJKLMNPQRSTUV"[(int(n//1e5)+(0 if z%2 else 5))%20]
    return z,band,c+r
ts=set()
for y in np.linspace(-1,1,9):
    for x in np.linspace(-1,1,9):
        la=LAT+y*110/111.2; lo=LON+x*110/111.2/math.cos(math.radians(LAT)); ts.add(tile(la,lo))
ts=sorted(ts); home=tile(LAT,LON)
def scenes(t):
    out=[]
    for m in MONTHS:
        pre=f"{P}{t[0]}/{t[1]}/{t[2]}/{int(m[:4])}/{int(m[4:])}/"
        try: ks=re.findall(r"<Prefix>([^<]+_L2A/)</Prefix>",get(f"{R}?list-type=2&prefix={pre}&delimiter=/").decode())
        except Exception: continue
        for k in ks:
            n=k.rstrip("/").split("/")[-1]
            try: j=json.loads(get(f"{R}{k}{n}.json"))["properties"]
            except Exception: continue
            out.append((j.get("eo:cloud_cover",99),j.get("s2:nodata_pixel_percentage",0),n.split("_")[2],R+k+"TCI.tif"))
    return t,out
with ThreadPoolExecutor(12) as ex: S=dict(ex.map(scenes,ts))
def score(s): return s[0]+s[1]*.25
best=min(S[home],key=score); print(CODE,len(ts),"tiles; home",best[:3],flush=True)
def order(t):
    # the same day as the middle where it is clear, so the light and the fields match; then the clearest others
    l=sorted(S[t],key=lambda s:score(s)-(12 if s[2]==best[2] else 0)); return [s for s in l if s[0]<35][:4]
BRIGHT=False
def grab(u,half,px):
    if BRIGHT:
        # The archive's ready-made pictures turn bright sand white. Its red, green and blue bands still hold the dunes.
        with ThreadPoolExecutor(3) as ex: b=list(ex.map(lambda n: band(u.replace("TCI",n),half,px),("B04","B03","B02")))
        v=np.stack(b,-1).astype(np.float32); lit=np.clip(v/6200,0,1)**.86*255; return np.where((v.min(-1)>0)[...,None],np.maximum(lit,1),0).astype(np.uint8)
    return np.moveaxis(band(u,half,px,3),0,-1)
def band(u,half,px,n=1):
    T=from_origin(-half,half,2*half/px,2*half/px)
    try:
        with rasterio.open("/vsicurl/"+u) as s, WarpedVRT(s,crs=CRS,transform=T,width=px,height=px,resampling=Resampling.bilinear) as v: return v.read() if n==3 else v.read(1)
    except Exception as e: print("miss",u[-40:],str(e)[:60]); return np.zeros((3,px,px),np.uint8) if n==3 else np.zeros((px,px),np.uint16)
def make(half,px,lst):
    with ThreadPoolExecutor(8) as ex: ims=list(ex.map(lambda u:grab(u,half,px),lst))
    # Pictures from other days are tinted to match where they meet, and melt into each other over a few kilometres.
    from scipy.ndimage import distance_transform_edt as edt, gaussian_filter as soft
    o=np.zeros((px,px,3),np.float32); have=np.zeros((px,px),bool); wide=max(6,int(px*.02))
    for a in ims:
        a=a.astype(np.float32); m=a.sum(-1)>0
        if not (m&~have).any(): continue
        both=m&have
        if both.sum()>400:
            clear=both&(a.max(-1)<170)&(o.max(-1)<170); clear=clear if clear.sum()>200 else both
            g=np.clip((np.median(o[clear],0)+4)/(np.median(a[clear],0)+4),.55,1.8); a=np.clip(a*g,0,255)
            k=np.clip(edt(have)/wide,0,1); k=np.where(m,k,1.)[...,None]; o=np.where(have[...,None],o*k+a*(1-k),np.where(m[...,None],a,o))
        else: o=np.where(have[...,None],o,np.where(m[...,None],a,0))
        have|=m
    if not have.all() and have.any():
        # A strip no satellite pass covers is open sea: it takes the colour of the water beside it.
        i=edt(~have,return_distances=False,return_indices=True); f=o[i[0],i[1]]; f=np.stack([soft(f[...,c],px*.02) for c in range(3)],-1); o=np.where(have[...,None],o,f)
    return o.astype(np.uint8)
ranked=[(i-(10 if t==home else 0),s[3]) for t in ts for i,s in enumerate(order(t))]
urls=[u for _,u in sorted(ranked,key=lambda q:q[0])]
far=make(110000,2048,urls); print("far gap",(far.sum(-1)==0).mean(),flush=True)
near4={tile(LAT+y*26/111.2,LON+x*26/111.2/math.cos(math.radians(LAT))) for y in(-1,0,1) for x in(-1,0,1)}
nu=[u for _,u in sorted([(i-(10 if t==home else 0),s[3]) for t in near4 if t in S for i,s in enumerate(order(t))],key=lambda q:q[0])]
near=make(26000,2048,nu)
if np.median(near.mean(-1))>140: BRIGHT=True; far,near=make(110000,2048,urls),make(26000,2048,nu)
def tone(im): a=im.astype(np.float32)/255; g=a.mean(-1,keepdims=True); return g+(a-g)*.92
far,near=tone(far),tone(near); sea=np.array([.035,.075,.13],np.float32)
far=np.where((far.sum(-1)<.01)[...,None],sea,far); near=np.where((near.sum(-1)<.01)[...,None],sea,near)
for a,n,q in((far,"far",68),(near,"near",70)): Image.fromarray((np.clip(a,0,1)*255).astype(np.uint8)).save(f"{O}{CODE}-{n}.webp",quality=q,method=4)
Z,H2=8,110.; n=2**Z; r,c=np.mgrid[0:256,0:256]; nn=(127.5-r)/127.5*H2; e=(c-127.5)/127.5*H2
la=LAT+np.degrees(nn/6371); lo=LON+np.degrees(e/6371/math.cos(math.radians(LAT)))
x=(lo+180)/360*n; y=(1-np.arcsinh(np.tan(np.radians(la)))/math.pi)/2*n
h=np.zeros((256,256),np.float32)
for k in set(zip(x.astype(int).ravel().tolist(),y.astype(int).ravel().tolist())):
    a=np.asarray(Image.open(io.BytesIO(get(f"https://s3.amazonaws.com/elevation-tiles-prod/terrarium/{Z}/{k[0]}/{k[1]}.png"))).convert("RGB")).astype(np.float32)
    m=(x.astype(int)==k[0])&(y.astype(int)==k[1]); q=a[((y[m]%1)*256).astype(int),((x[m]%1)*256).astype(int)]; h[m]=q[:,0]*256+q[:,1]+q[:,2]/256-32768
h=np.maximum(h,0); Image.fromarray((h/max(1,h.max())*255).astype(np.uint8)).save(f"{O}{CODE}-high.webp",lossless=True)
print(f'  land("{CODE}", {LAT}, {LON}, {h.max()/1000:.3f}),')
print(CODE,"done",[os.path.getsize(f"{O}{CODE}-{n}.webp")//1024 for n in("far","near","high")],flush=True)
