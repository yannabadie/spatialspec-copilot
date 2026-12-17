#!/usr/bin/env python3
"""Measure rendered tabletop contour edges against TV/table raw anchors (TV+table camera solve)."""
import subprocess, math, sys, json

TV_XC, TV_YC, TV_ZC, TV_HW, TV_HH = -0.02, 1.55, -3.87, 1.030, 0.585
TBL_CX, TBL_CZ, TBL_A, TBL_B = 0.12055, -0.41624, 0.782, 0.4637
TBL_TOP_Y = 0.542
TBL_FRONT_Z, TBL_BACK_Z = 0.055, -0.885
TBL_LEFT_X, TBL_RIGHT_X = -0.662, 0.903
CONTOUR_Y = 0.548

def load_rgb(path):
    info = subprocess.check_output(['sips','-g','pixelWidth','-g','pixelHeight',path]).decode()
    w = int([line.split(':')[1].strip() for line in info.splitlines() if 'pixelWidth' in line][0])
    h = int([line.split(':')[1].strip() for line in info.splitlines() if 'pixelHeight' in line][0])
    raw = subprocess.check_output(['ffmpeg','-loglevel','error','-i',path,'-f','rawvideo','-pix_fmt','rgb24','-'])
    return w,h,raw

def pix(raw,w,x,y):
    i=(y*w+x)*3
    return raw[i],raw[i+1],raw[i+2]

def lum(raw,w,x,y):
    r,g,b=pix(raw,w,x,y); return (r+g+b)/3.0

def comps_from_mask(mask):
    seen=set(); comps=[]
    for pt in mask:
        if pt in seen: continue
        st=[pt]; seen.add(pt); c=[]
        while st:
            x,y=st.pop(); c.append((x,y))
            for dx,dy in ((1,0),(-1,0),(0,1),(0,-1)):
                n=(x+dx,y+dy)
                if n in mask and n not in seen:
                    seen.add(n); st.append(n)
        comps.append(c)
    return comps

def find_tv_bbox(w,h,raw):
    # dark TV rectangle in central upper band; ignore ceiling light bar
    x0,x1=int(.25*w),int(.75*w); y0,y1=int(.28*h),int(.62*h)
    mask=set()
    for y in range(y0,y1):
        for x in range(x0,x1):
            if lum(raw,w,x,y)<60: mask.add((x,y))
    cs=comps_from_mask(mask)
    best=max(cs,key=len)
    xs=sorted(x for x,y in best); ys=sorted(y for x,y in best)
    bx0,bx1=min(xs),max(xs); by0,by1=min(ys),max(ys)
    # refine outer dark bezel by scanning transitions lum<90 near boundaries
    def scan_x(xs_start,xs_end,step,y):
        for x in range(xs_start,xs_end,step):
            if lum(raw,w,x,y)<95: return x
        return None
    midy=(by0+by1)//2; midx=(bx0+bx1)//2
    l=scan_x(bx0-25,bx0+25,1,midy) or bx0
    r=None
    for x in range(bx1+25,bx1-25,-1):
        if lum(raw,w,x,midy)<60: r=x; break
    r=r or bx1
    t=None
    for y in range(by0-25,by0+25):
        if lum(raw,w,midx,y)<60: t=y; break
    t=t or by0
    b=None
    for y in range(by1+25,by1-25,-1):
        if lum(raw,w,midx,y)<60: b=y; break
    b=b or by1
    return (l,r,t,b)

def table_boundary_points(w,h,raw):
    # dark table top component around lower center
    boxes=[(.175*w,.665*h,.411*w,.890*h),  # inspector
           (.676*w,.665*h,.880*w,.995*h),  # copilot
           (.372*w,.842*h,.655*w,.935*h),  # gaze bar
           (.372*w,.520*h,.662*w,.655*h)]  # header
    def in_box(x,y,b):
        return b[0]<=x<=b[2] and b[1]<=y<=b[3]
    mask=set()
    for y in range(int(.65*h),int(.95*h),2):
        for x in range(int(.12*w),int(.88*w),2):
            r,g,b=pix(raw,w,x,y)
            if (r+g+b)/3<80 and g-r<25 and max(r,g,b)<95:
                mask.add((x//2*2,y//2*2))
    seed=min(mask,key=lambda p:(p[0]-w*0.50)**2+(p[1]-h*0.82)**2)
    seen={seed}; st=[seed]
    while st:
        x,y=st.pop()
        for dx,dy in ((2,0),(-2,0),(0,2),(0,-2),(2,2),(-2,2),(2,-2),(-2,-2)):
            n=(x+dx,y+dy)
            if n in mask and n not in seen: seen.add(n); st.append(n)
    raw_pts=[]
    for (x,y) in seen:
        for dx,dy in ((2,0),(-2,0),(0,2),(0,-2)):
            n=(x+dx,y+dy)
            if n not in seen:
                r,g,b=pix(raw,w,n[0],n[1])
                if (r+g+b)/3>120 or (g>r+35 and g>120):
                    if not any(in_box(x,y,b) for b in boxes):
                        raw_pts.append((x,y))
                    break
    # keep the outermost table silhouette point per angular bin around the table centroid
    ccx=sum(x for x,y in seen)/len(seen); ccy=sum(y for x,y in seen)/len(seen)
    bins={}
    for (x,y) in raw_pts:
        ang=int((math.degrees(math.atan2(y-ccy,x-ccx))+360.0)%360.0)
        rad2=(x-ccx)**2+(y-ccy)**2
        if ang not in bins or rad2>bins[ang][0]:
            bins[ang]=(rad2,(x,y))
    pts=[v[1] for v in bins.values()]
    return pts, boxes

def project(pt,cam,w,h):
    X,Y,Z=pt; camX,camY,camZ,f=cam; cx,cy=w/2.0,h/2.0
    D=camZ-Z
    return (cx+f*(X-camX)/D, cy-f*(Y-camY)/D)

def ellipse_params_px(cam,w,h):
    cx,cy=w/2.0,h/2.0; camX,camY,camZ,f=cam
    out=[]
    for i in range(360):
        t=2*math.pi*i/360
        X=TBL_CX+TBL_A*math.cos(t); Z=TBL_CZ+TBL_B*math.sin(t)
        out.append(project((X,TBL_TOP_Y,Z),cam,w,h))
    return out

def nearest_dist(u,v,pts):
    best=1e18
    for x,y in pts:
        d=(x-u)**2+(y-v)**2
        if d<best: best=d
    return math.sqrt(best)

def solve_camera(w,h,raw,tvp,bpts,f0):
    """Solve camera (x, height, z) from TV outer edges + table silhouette points.
    Focal comes from the emulator's 80-degree FOV (f0); TV width/height and the table
    silhouette both constrain the pose. Returns (camX, camY, camZ, f0)."""
    cx,cy=w/2.0,h/2.0
    l,r,t,b=[float(v) for v in tvp]
    D=f0*(TV_HW*2)/(r-l)
    cam=[TV_XC-((l+r)/2-cx)*D/f0, TV_YC+((t+b)/2-cy)*D/f0, D+TV_ZC]
    def loss(c):
        camX,camY,camZ=c
        D2=camZ-TV_ZC
        if D2<0.5: return 1e18
        pl=cx+f0*(TV_XC-TV_HW-camX)/D2; pr=cx+f0*(TV_XC+TV_HW-camX)/D2
        pt=cy-f0*(TV_YC+TV_HH-camY)/D2; pb=cy-f0*(TV_YC-TV_HH-camY)/D2
        L=2.0*((l-pl)**2+(r-pr)**2+(t-pt)**2+(b-pb)**2)
        ep=ellipse_params_px((camX,camY,camZ,f0),w,h)
        for u,v in bpts:
            d=nearest_dist(u,v,ep)
            if d<0.012*w:
                L += min(d,0.007*w)**2
        return L
    steps=[0.01,0.01,0.02]
    best=loss(cam)
    for it in range(140):
        improved=False
        for i in range(3):
            for sign in (-1,1):
                c2=cam[:]; c2[i]+=sign*steps[i]
                lv=loss(c2)
                if lv<best:
                    best=lv; cam=c2; improved=True
        if not improved:
            steps=[s*0.5 for s in steps]
            if steps[2]<0.0005: break
    return cam+[f0]

def fit_ellipse_bounds(pts):
    def solve_linear(A,b):
        n=len(b); M=[row[:]+[b[i]] for i,row in enumerate(A)]
        for i in range(n):
            piv=max(range(i,n),key=lambda r:abs(M[r][i])); M[i],M[piv]=M[piv],M[i]
            if abs(M[i][i])<1e-14: return None
            d=M[i][i]
            for j in range(i,n+1): M[i][j]/=d
            for r in range(n):
                if r!=i:
                    f=M[r][i]
                    if f:
                        for j in range(i,n+1): M[r][j]-=f*M[i][j]
        return [M[i][n] for i in range(n)]
    mx=sum(x for x,z in pts)/len(pts); mz=sum(z for x,z in pts)/len(pts)
    rows=[]; rhs=[]
    for x,z in pts:
        x-=mx; z-=mz; rows.append([x*x,x*z,z*z,x,z]); rhs.append(1.0)
    A=[[sum(r[i]*r[j] for r in rows) for j in range(5)] for i in range(5)]
    B=[sum(r[i]*bb for r,bb in zip(rows,rhs)) for i in range(5)]
    sol=solve_linear(A,B); A,B,C,D,E=sol; det=4*A*C-B*B
    cx0=(-2*C*D+B*E)/det; cz0=(B*D-2*A*E)/det
    val=A*cx0*cx0+B*cx0*cz0+C*cz0*cz0+D*cx0+E*cz0-1; denom=A*C-B*B/4
    ax=math.sqrt(max(0,-val*C/denom)); az=math.sqrt(max(0,-val*A/denom))
    return cx0+mx,cz0+mz,ax,az

def contour_points(w,h,raw):
    boxes=[(.175*w,.665*h,.411*w,.890*h),(.676*w,.665*h,.880*w,.995*h),
           (.372*w,.842*h,.655*w,.935*h),(.372*w,.520*h,.662*w,.655*h)]
    def in_ui(x,y):
        return any(b[0]<=x<=b[2] and b[1]<=y<=b[3] for b in boxes)
    green=set()
    for y in range(int(.64*h),h):
        for x in range(int(.20*w),int(.86*w)):
            if in_ui(x,y): continue
            r,g,b=pix(raw,w,x,y)
            if g>130 and g-r>45 and g-b>8 and g>=b:
                green.add((x,y))
    cs=comps_from_mask(green)
    pts=[]
    for c in cs:
        if len(c)<int(20*(w/1400.0)**2): continue
        xs=[a for a,b in c]; ys=[b for a,b in c]
        xc=sum(xs)/len(c); yc=sum(ys)/len(c)
        # drop the small reticle ring around the model base (near table center upper area)
        if abs(xc-w*.542)<w*.035 and abs(yc-h*.805)<h*.025 and len(c)>int(250*(w/1400.0)**2):
            continue
        pts += c
    return pts

def measure(path):
    w,h,raw=load_rgb(path)
    scale=w/1400.0
    f0=(w/2.0)/math.tan(math.radians(40.0))
    tvp=find_tv_bbox(w,h,raw)
    bpts,boxes=table_boundary_points(w,h,raw)
    cam=solve_camera(w,h,raw,tvp,bpts,f0)
    tvp2=tuple(round(v,1) for v in tvp)
    cpts=contour_points(w,h,raw)
    cx,cy=w/2.0,h/2.0; camX,camY,camZ,f=cam
    wpts=[]
    for u,v in cpts[::2]:
        t=(camY-CONTOUR_Y)*f/(v-cy)
        x=camX+t*(u-cx)/f; z=camZ-t
        if math.hypot(x-TBL_CX,z-TBL_CZ) < 0.30:
            continue
        wpts.append((x,z))
    xc,zc,a,b=fit_ellipse_bounds(wpts)
    front=zc+b; back=zc-b; left=xc-a; right=xc+a
    res={
      'image':path,'size':[w,h],'tv_bbox_px':tvp2,'table_boundary_points':len(bpts),'contour_pixels':len(cpts),
      'camera':{'x_m':round(cam[0],4),'height_m':round(cam[1],4),'z_m':round(cam[2],4),'focal_px':round(cam[3],1)},
      'contour_ellipse':{'center_x_m':round(xc,4),'center_z_m':round(zc,4),'a_x_m':round(a,4),'b_z_m':round(b,4)},
      'edges_m':{'front_z':round(front,4),'back_z':round(back,4),'left_x':round(left,4),'right_x':round(right,4)},
      'table_anchor_m':{'front_z':TBL_FRONT_Z,'back_z':TBL_BACK_Z,'left_x':TBL_LEFT_X,'right_x':TBL_RIGHT_X},
      'errors_cm':{
        'front':round((front-TBL_FRONT_Z)*100,2),
        'back':round((back-TBL_BACK_Z)*100,2),
        'left':round((left-TBL_LEFT_X)*100,2),
        'right':round((right-TBL_RIGHT_X)*100,2)
      }
    }
    return res

if __name__=='__main__':
    for p in sys.argv[1:]:
        print(json.dumps(measure(p),indent=2))
