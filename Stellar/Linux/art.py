"""Draw a pair of original, static wallpapers at build time. No desktop renderer runs."""
import math
import random
import sys
from pathlib import Path
from PIL import Image, ImageDraw, ImageFilter, ImageColor

W, H = 1920, 1200
def rgb(c):
    return ImageColor.getrgb(c) if isinstance(c, str) else c

def mix(a,b,t):
    return tuple(round(x + (y-x)*t) for x,y in zip(rgb(a),rgb(b)))

def landscape(day):
    r=random.Random(47)
    img=Image.new("RGB",(W,H))
    d=ImageDraw.Draw(img)
    sky=("#815cb6","#fba5c7","#ffe5c5","#fda1c3","#733e86") if day else (
        "#110e31","#523881","#ff96ad","#794677","#201438")
    stops=(0,515,815,940,H)
    for i in range(4):
        a,b=stops[i:i+2]
        for y in range(a,b):
            d.line((0,y,W,y),mix(sky[i],sky[i+1],(y-a)/(b-a)))
    mx,my=1405,345
    def glow(x,y,size,color):
        mask=Image.new("L",(W,H))
        ImageDraw.Draw(mask).ellipse((x-size,y-size,x+size,y+size),200)
        img.paste(rgb(color),(0,0,W,H),mask.filter(ImageFilter.GaussianBlur(size*.73)))
    glow(mx,my,176,"#fff7bf" if day else "#fa89d1")
    for _ in range(620):
        x,y=r.randrange(W),r.randrange(730)
        t=r.uniform(0.18,0.86)
        s=r.choice([1,1,1,1,2,2,3])
        c=mix(img.getpixel((x,y)),"#fff8f5",t)
        d.ellipse((x-s,y-s,x+s,y+s),c)
        if s==3 and r.random()<.4:
            d.polygon([(x-6,y),(x-1,y-2),(x,y-11),(x+2,y-1),(x+6,y),(x+1,y+2),(x,y+11),(x-1,y+2)],"#ffeed5")
    for radius in (123,137,200):
        d.ellipse((mx-radius,my-radius,mx+radius,my+radius),outline=mix(img.getpixel((mx,my)),"#ffeddf",.33),width=2)
    for radius in range(109,0,-1):
        d.ellipse((mx-radius,my-radius,mx+radius,my+radius),mix("#fffde7","#ffcacc",.6*(radius/110)**3))
    for x,y in [(520,285),(1235,212),(1064,410)]:
        for i in range(160):
            v=round(y-i*.54)
            d.line((x+i,v,x+i,v+int(3*(1-i/160))),mix("#fff5e3",img.getpixel((x+i,v)),i/160))
        d.polygon([(x-8,y),(x-2,y-2),(x,y-11),(x+2,y-2),(x+8,y),(x+2,y+2),(x,y+11),(x-2,y+2)],"#fff8d7")
    for i in range(38):
        x,y=r.randint(0,W),r.randint(420,705)
        w=r.randint(30,220)
        d.ellipse((x-w,y-2,x+w,y+r.randint(3,10)),mix(img.getpixel((min(x,W-1),y)),"#ffd6db",.25))
    # Mountain silhouettes fade toward the island. Their reflection breaks into ripples.
    water=839
    for j,c in enumerate(("#ac6eab","#89589b","#583973","#291940")):
        if day:c=mix(c,"#ffb4df",.24)
        xs=[i*60 for i in range(34)]
        pts=[(x,570+j*59+107*math.sin(x/520)+49*math.sin(x/140+j*2)+r.randrange(-32,32)) for x in xs]
        pts=[(x,min(water-10,round(y+130*(x/W)**2))) for x,y in pts]
        d.polygon(pts+[(W,water),(0,water)],c)
        if j==3:
            for (x,y),(xx,yy) in zip(pts,pts[1:]):
                for n in range(0,60,5):
                    h=r.randint(8,61)
                    k=y+(yy-y)*n/60
                    d.polygon([(x+n-10,k+6),(x+n,k-h),(x+n+11,k+6)],c)
    dark="#281836" if day else "#150f2c"
    for x in range(0,W,8):
        if r.random()<.42:
            y=water-r.randint(2,25)
            d.rectangle((x,y,x+10,water),dark)
            d.rectangle((x+2,y+2,x+5,y+5),r.choice(["#ffe0a3","#ff9c9e","#b889bb"]))
    # Gate on a small island
    for x in (1296,1514):
        d.polygon([(x-19,water),(x-9,592),(x+9,592),(x+20,water)],dark)
        d.line((x+6,606,x+10,water), "#be587a",4)
    d.rectangle((1240,638,1570,655),dark)
    d.rectangle((1386,580,1424,646),dark)
    d.polygon([(1187,540),(1260,563),(1550,563),(1623,540),(1597,577),(1544,593),(1266,593),(1213,577)],dark)
    d.line([(1197,553),(1260,571),(1550,571),(1613,553)],"#c6527b",5)
    d.ellipse((1180,810,1630,855),dark)
    for y in range(water+1,H,2):
        w=round((y-water)*.23)+2
        strip=img.crop((0,max(0,water-(y-water)),W,max(0,water-(y-water))+2))
        col=img.getpixel((0,y))
        img.paste(Image.blend(strip,Image.new("RGB",strip.size,col),.42+.54*(y-water)/(H-water)),(r.randint(-w,w),y))
        for _ in range(4):
            x=r.randrange(W)
            d.line((x,y,x+r.randrange(5,98),y),mix(col,"#ffc4e5",r.random()*.28))
        if r.random()<.76:
            x=mx+r.randint(-85-w,85+w)
            d.line((x,y,x+r.randint(7,96),y),mix(col,"#ffebc4",r.uniform(.2,.8)),2)
    d.ellipse((-600,925,1170,1730),dark)
    d.ellipse((1410,1050,2310,1580),dark)
    # A small cat overlooking the water
    x,y=381,817
    d.ellipse((x-79,y+33,x+72,y+205),dark)
    d.arc((x-216,y+59,x+1,y+155),8,185,dark,24)
    d.ellipse((x-89,y-58,x+89,y+77),dark)
    for side in (-1,1):
        d.polygon([(x+side*83,y),(x+side*84,y-99),(x+side*17,y-43)],dark)
        d.polygon([(x+side*67,y-34),(x+side*74,y-75),(x+side*36,y-49)],"#bd6598")
        d.ellipse((x+side*39-6,y-5,x+side*39+6,y+11),"#fff5df")
        d.ellipse((x+side*55-10,y+15,x+side*55+10,y+22),"#eb88ac")
    for x0 in (x-9,x+9): d.arc((x0-9,y+2,x0+9,y+20),0,180,"#ffbfd5",4)
    d.line((317,887,443,887),"#e97da4",12)
    for side in (-1,1):
        d.polygon([(x,887),(x+side*37,867),(x+side*33,908)],"#fa91bc")
        d.polygon([(x,887),(x+side*25,880),(x+side*21,895)],"#bc4e95")
    d.ellipse((371,878,391,898),"#ffd880")
    def flower(x,y,z):
        c=r.choice(["#fc87bb","#ffb9db","#ef6aa6","#ffe2e9","#de79bc"])
        t=r.uniform(0,6)
        for j in range(5):
            a=t+math.tau*j/5
            u=x+math.cos(a)*z*.62;v=y+math.sin(a)*z*.62
            for scale,tint in ((.46,mix(c,"#fff8f2",.47)),(.395,c),(.24,mix(c,"#da4384",.2))):
                k=z*scale
                d.ellipse((u-k,v-k,u+k,v+k),tint)
        k=z*.225
        d.ellipse((x-k,y-k,x+k,y+k),"#ffe7a9")
        if z>25:
            for j in range(8):
                a=math.pi*j/4
                d.line((x,y,x+z*.46*math.cos(a),y+z*.46*math.sin(a)),"#fff3ca",2)
    flower(434,748,26)
    petals=[]
    for edge in (0,W):
        left=1 if edge==0 else -1
        for bottom in (False,True):
            for i in range(15):
                a=r.uniform(.05,1.4);length=(r.uniform(300,850) if not bottom else r.uniform(150,440))
                a0=0 if not bottom else H
                end=(edge+left*math.cos(a)*length, a0+(1 if not bottom else -1)*math.sin(a)*length*.49)
                mid=((edge+end[0])/2,(a0+end[1])/2+r.randint(-68,68))
                width=r.randint(5,20)
                def branch(f):
                    return tuple(round((1-f)**2*u+2*f*(1-f)*v+f*f*w)
                                 for u,v,w in zip((edge,a0),mid,end))
                for step in range(24):
                    d.line((branch(step/24),branch((step+1)/24)),dark,max(2,int(width*(1-step/24))))
                petals.append((*branch(1),r.uniform(15,24)))
                for j in range(14):
                    f=r.uniform(.08,1)
                    bx,by=branch(f)
                    cx=round(bx+r.uniform(-41,41))
                    cy=round(by+r.uniform(-41,41))
                    d.line((bx,by,cx,cy),dark,3)
                    petals.append((cx,cy,r.uniform(9,40)*(1.14-f*.53)))
    for cx,cy,z in sorted(petals,key=lambda p:p[2]):
        flower(cx,cy,z)
    for i in range(75):
        x,y=r.randrange(W),r.randrange(H)
        z=r.randint(3,14)
        d.polygon([(x-z,y+z),(x-z*.5,y),(x+z,y-z),(x+z*.4,y)],r.choice(["#ffd9e7","#fb89bf","#d472ae"]))
    return img

if __name__=="__main__":
    out=Path(sys.argv[1])
    out.mkdir(parents=True,exist_ok=True)
    for day,name in enumerate(("night","bloom")):
        scene=landscape(day)
        scene.save(out/(name+".png"))
        if not day:
            boot=scene.resize((1024,768))
            Image.blend(boot,Image.new("RGB",boot.size,"#160c26"),.72).save(out/"boot.png")
