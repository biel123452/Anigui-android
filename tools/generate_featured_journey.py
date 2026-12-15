from PIL import Image, ImageDraw, PngImagePlugin
import random, math, tempfile
from pathlib import Path
r = random.Random(71042)
W,H=420,180
worlds=['Ghibli', 'Neo-Tokyo', 'Hyrule', 'Space outpost', 'Mushroom Kingdom']
P=Path(tempfile.mkdtemp(prefix='lume-featured-'))
# Sky extends across the view, with a continuous tile to permit seamless slow motion.
sky=Image.new('RGBA',(W,H)); d=ImageDraw.Draw(sky)
stops=[(0,(33,44,83)),(42,(68,74,115)),(75,(149,102,134)),(104,(239,154,147)),(130,(253,193,152)),(179,(225,172,133))]
for y in range(H):
 for (y0,c0),(y1,c1) in zip(stops,stops[1:]):
  if y0<=y<=y1:
   k=(y-y0)/(y1-y0); c=tuple(round((a+(b-a)*k)/5)*5 for a,b in zip(c0,c1)); d.line((0,y,W,y), fill=(*c,255)); break
# stars (repeated sky scrolls very slowly)
for _ in range(34):
 x=r.randrange(0,W); y=r.randrange(5,65)
 d.rectangle((x,y,x+1,y+1),fill=(250,221,190,190))
sky.save(P/'sky.png')

cloud=Image.new('RGBA',(W,H));d=ImageDraw.Draw(cloud)
for cx,y,scale in [(38,55,1),(159,40,1),(275,63,1),(380,30,1),(465,55,1)]:
 for dx,dy,rad in [(-18,4,10),(-7,0,15),(8,-2,18),(23,5,10)]:
  d.ellipse((cx+dx-rad,y+dy-rad//2,cx+dx+rad,y+dy+rad//2), fill=(248,196,181,110))
 d.rectangle((cx-28,y+3,cx+37,y+8),fill=(248,196,181,105))
# Compose wrap-edge cloud pieces by repeating drawing at x-420.
# Exact edge strips are tiled dynamically.
cloud.save(P/'cloud.png')
far=Image.new('RGBA',(W,H));d=ImageDraw.Draw(far)
for shift in (-W,0,W):
 pts=[(shift-25,128),(shift+5,112),(shift+43,102),(shift+71,86),(shift+98,99),(shift+144,75),(shift+180,103),(shift+213,97),(shift+250,82),(shift+282,106),(shift+312,91),(shift+352,108),(shift+386,101),(shift+420,120),(shift+445,128)]
 d.polygon(pts,fill=(89,102,119,255))
 pts=[(shift-20,137),(shift+18,120),(shift+48,114),(shift+85,121),(shift+130,104),(shift+159,117),(shift+205,109),(shift+243,124),(shift+288,113),(shift+335,124),(shift+365,112),(shift+410,129),(shift+445,138)]
 d.polygon(pts,fill=(72,99,104,255))
 d.polygon([(shift,140),(shift+47,130),(shift+101,134),(shift+144,119),(shift+201,129),(shift+258,121),(shift+315,137),(shift+367,125),(shift+420,136),(shift+420,151),(shift,151)],fill=(64,91,85,255))
far.save(P/'far.png')

mid=Image.new('RGBA',(W*5,H));d=ImageDraw.Draw(mid)
# texture/detail helpers: all coordinates local to the 420-pixel world

def line(points,c,w=1): d.line(points,fill=c,width=w)
def poly(pts,c,outline=None): d.polygon(pts,fill=c,outline=outline)
def rect(b,c,outline=None,w=1): d.rectangle(b,fill=c,outline=outline,width=w)
def window(x,y,w=5,h=6,lit=(255,210,135)):
 rect((x,y,x+w,y+h),(39,37,55));rect((x+1,y+1,x+w-1,y+h-1),lit);line([(x+w//2,y+1),(x+w//2,y+h-1)],(146,108,88))
def tree(x,y,scale=1,blossom=False):
 trunk=(69,50,56); leaf=(78,113,82) if not blossom else (199,116,148); bright=(112,145,101) if not blossom else (242,154,180); shadow=(52,84,72) if not blossom else (144,81,124)
 rect((x-3*scale,y-26*scale,x+3*scale,y),trunk)
 line([(x,y-17*scale),(x-10*scale,y-31*scale)],trunk,2*scale)
 for dx,dy,rad in [(-11,-30,10),(0,-36,14),(12,-29,10),(-3,-25,12)]:
  d.ellipse((x+(dx-rad)*scale,y+(dy-rad//2)*scale,x+(dx+rad)*scale,y+(dy+rad//2)*scale),fill=shadow)
  d.ellipse((x+(dx-rad+2)*scale,y+(dy-rad//2-2)*scale,x+(dx+rad-1)*scale,y+(dy+rad//2-3)*scale),fill=leaf)
  d.rectangle((x+(dx-4)*scale,y+(dy-rad//2-2)*scale,x+(dx+3)*scale,y+(dy-rad//2)*scale),fill=bright)

def roof(x1,x2,peak,base,col=(51,65,73)):
 poly([(x1-7,base),(x1+2,base-3),((x1+x2)//2,peak),(x2-2,base-3),(x2+7,base),(x2+4,base+3),(x1-3,base+3)],(35,38,52))
 poly([(x1,base-2),((x1+x2)//2,peak+3),(x2,base-2)],col)
 line([(x1,base-2),((x1+x2)//2,peak+3),(x2,base-2)],(119,130,122),1)
 for yy in range(peak+6,base-3,4):
  frac=(yy-peak)/(base-peak); midx=(x1+x2)//2; half=int((x2-x1)*frac/2)
  line([(midx-half,yy),(midx+half,yy)],(72,88,91))

def house(x,y,width=67,height=42):
 rect((x-3,y-height+6,x+width+3,y+3),(36,34,50))
 rect((x,y-height+8,x+width,y),(130,65,66))
 for xx in range(x+4,x+width,12):rect((xx,y-height+10,xx+1,y),(78,47,55))
 rect((x,y-height+23,x+width,y-height+25),(64,47,50))
 for xx in range(x+6,x+width-4,12):window(xx,y-height+13,7,8)
 for xx in range(x+6,x+width-4,12):window(xx,y-height+28,7,7)
 roof(x-2,x+width+2,y-height-14,y-height+7)

def skyscraper(x,y,w,h,base,accent):
 rect((x-3,y-h-4,x+w+2,y+1),(30,31,49))
 rect((x,y-h,x+w,y),base)
 rect((x+2,y-h+1,x+w-2,y-h+3),accent)
 for yy in range(y-h+9,y-6,8):
  for xx in range(x+5,x+w-4,7):
   col= r.choice([(253,183,114),(116,190,207),(232,116,153),(72,101,120),(49,69,90)])
   rect((xx,yy,xx+3,yy+4),col)
 line([(x+w-3,y-h+7),(x+w-3,y-5)],(43,45,68))

def spire(x,y,w,h):
 rect((x,y-h+16,x+w,y),(80,79,97),(38,38,57))
 for yy in range(y-h+23,y-8,13):
  for xx in range(x+3,x+w-3,7):
   if r.random()<.7:rect((xx,yy,xx+3,yy+6),(248,191,119))
 poly([(x-5,y-h+16),(x+w//2,y-h-5),(x+w+5,y-h+16)],(52,67,92),(34,38,58))
 line([(x+w//2,y-h-4),(x+w//2,y-h-12)],(33,37,55))
 poly([(x+w//2+1,y-h-12),(x+w//2+12,y-h-9),(x+w//2+1,y-h-6)],(218,115,113))

def dome(x,y,w,h,col):
 rect((x-3,y-h//2,x+w+3,y),(39,43,56))
 d.ellipse((x,y-h,x+w,y+2),fill=col,outline=(47,48,59),width=2)
 rect((x-1,y-h//3,x+w+1,y),(111,91,77),(42,45,55))
 for xx in range(x+6,x+w-2,12):rect((xx,y-h//4,xx+5,y-h//4+5),(250,189,120))

def mushroom(x,y,s):
 rect((x-5*s,y-27*s,x+5*s,y),(238,219,177),(71,57,64))
 d.ellipse((x-16*s,y-43*s,x+16*s,y-15*s),fill=(169,63,77),outline=(64,44,57),width=1)
 rect((x-15*s,y-29*s,x+15*s,y-24*s),(165,62,72))
 for dx,dy,rad in [(-8,-34,3),(5,-39,4),(10,-29,2),(-2,-27,2)]:
  d.ellipse((x+(dx-rad)*s,y+(dy-rad)*s,x+(dx+rad)*s,y+(dy+rad)*s),fill=(251,224,191))

# 1: lush spirit-town lake and bathhouse
X=0
poly([(X,146),(X+70,126),(X+115,143),(X+165,125),(X+225,148),(X+280,137),(X+330,148),(X+420,133),(X+420,171),(X,171)],(72,112,91))
rect((X+40,143,X+405,170),(79,120,132))
for _ in range(55):
 xx=X+r.randrange(50,410); yy=r.randrange(147,168);line([(xx,yy),(xx+r.randrange(2,10),yy)],r.choice([(126,164,167),(188,177,158),(104,144,153)]))
house(X+195,147,100,58); house(X+263,148,50,38)
rect((X+212,89,X+274,99),(48,41,51));rect((X+218,92,X+268,96),(237,187,130))
for j in range(4):line([(X+225+j*11,92),(X+225+j*11,96)],(106,73,69))
roof(X+215,X+272,73,90,(53,74,78))
for xx in [X+187,X+300]:
 line([(xx,119),(xx,139)],(68,48,45));d.ellipse((xx-3,127,xx+3,136),fill=(255,164,93),outline=(123,65,55))
line([(X+130,155),(X+199,155)],(109,55,54),2)
for xx in range(X+135,X+198,9):line([(xx,151),(xx,161)],(91,51,49),2)
tree(X+47,155,2,True);tree(X+366,157,2)

# 2: tall neon city skyline
X=420
poly([(X,164),(X,123),(X+45,128),(X+80,114),(X+145,122),(X+190,99),(X+240,126),(X+295,110),(X+360,124),(X+420,112),(X+420,172)],(50,62,79))
for x,w,h in [(18,40,77),(58,33,108),(94,49,90),(144,31,126),(178,43,107),(224,30,72),(259,47,118),(310,37,99),(349,40,132),(392,27,76)]:
 skyscraper(X+x,166,w,h,r.choice([(55,61,84),(60,60,80),(69,65,84)]),r.choice([(241,124,151),(129,198,204),(252,186,111)]))
rect((X+97,80,X+139,104),(32,36,56),(228,122,148))
rect((X+101,84,X+135,100),(89,105,139));line([(X+104,88),(X+132,88)],(255,207,168),2);line([(X+104,94),(X+124,94)],(210,152,171),2)
for xx in [X+65,X+154,X+275,X+359]:
 line([(xx,51),(xx,30)],(45,40,58));rect((xx-1,28,xx+1,31),(255,155,123))
line([(X,139),(X+420,139)],(32,37,49),3);line([(X,135),(X+420,135)],(222,155,139))

# 3: expansive green mountains and fairy-tale castle
X=840
poly([(X,163),(X,134),(X+45,121),(X+93,134),(X+139,111),(X+180,123),(X+233,105),(X+288,133),(X+333,116),(X+380,136),(X+420,128),(X+420,172)],(75,117,91))
poly([(X+155,164),(X+177,116),(X+223,99),(X+273,118),(X+301,164)],(87,105,93))
rect((X+193,107,X+258,152),(108,100,105),(44,43,57));rect((X+179,132,X+275,157),(93,91,97),(45,45,57))
spire(X+184,151,24,87);spire(X+245,151,23,93);spire(X+216,146,28,123)
for xx in range(X+193,X+273,11):
 for yy in [139,150]:rect((xx,yy,xx+5,yy+5),(250,199,128))
poly([(X+171,159),(X+285,159),(X+310,170),(X+151,170)],(87,85,89))
for xx in [X+18,X+57,X+320,X+390]:tree(xx,163,2)
# small water cascade and bridge
poly([(X+220,160),(X+230,160),(X+248,175),(X+200,175)],(135,186,184));line([(X+170,166),(X+284,166)],(140,101,76),3)

# 4: desert spaceport and moons, original science-fiction motifs
X=1260
poly([(X,165),(X,137),(X+50,113),(X+91,135),(X+135,119),(X+181,136),(X+230,111),(X+277,129),(X+317,115),(X+372,139),(X+420,127),(X+420,172)],(149,116,107))
poly([(X,162),(X+56,144),(X+109,153),(X+151,137),(X+193,150),(X+259,135),(X+310,151),(X+373,139),(X+420,154),(X+420,172),(X,172)],(180,132,107))
dome(X+83,157,62,63,(185,148,120));dome(X+146,159,77,83,(202,160,126));dome(X+229,160,52,55,(170,137,117))
rect((X+287,103,X+314,161),(100,87,82),(51,49,53));poly([(X+284,103),(X+299,71),(X+317,103)],(146,119,102),(51,49,53))
for yy in range(110,150,9):window(X+294,yy,6,5)
# small flying craft silhouette
poly([(X+40,90),(X+54,86),(X+73,88),(X+80,94),(X+58,93),(X+43,98)],(47,48,59))
line([(X+58,94),(X+45,106)],(65,63,66),2)
for xx in [X+30,X+335,X+380]:
 rect((xx,138,xx+5,165),(95,79,73));poly([(xx-8,140),(xx+2,131),(xx+13,140)],(131,107,90))

# 5: playful mushroom landscape, inspired by classic platformers
X=1680
poly([(X,167),(X,137),(X+30,130),(X+69,140),(X+110,125),(X+162,139),(X+204,121),(X+250,135),(X+305,119),(X+352,136),(X+420,124),(X+420,172)],(97,145,95))
for xx,y,scale in [(X+26,161,1),(X+105,154,2),(X+225,160,2),(X+352,160,2),(X+403,160,1)]:mushroom(xx,y,scale)
for xx,h in [(X+68,30),(X+282,43),(X+330,29)]:
 rect((xx,164-h,xx+25,164),(54,127,93),(32,69,62));rect((xx-3,164-h,xx+28,169-h),(75,157,111),(32,69,62));line([(xx+5,166-h),(xx+5,162)],(128,191,139),2)
for xx in [X+4,X+160,X+390]: tree(xx,160,1)
for xx,yy in [(X+148,88),(X+258,98),(X+390,78)]:
 rect((xx,yy,xx+22,yy+12),(198,145,99),(95,71,71))
 for j in [5,12,18]: rect((xx+j,yy+3,xx+j+2,yy+5),(244,202,143))

# Fine glowing lanterns, flora and repeating details; ground stays uniform in every world.
for wi in range(5):
 xx=wi*W
 for k in range(30):
  x=xx+r.randrange(0,W); y=r.randrange(158,170)
  col=r.choice([(150,155,110),(199,174,126),(102,133,91)])
  line([(x,y),(x+r.randrange(1,4),y)],col)
mid.save(P/'mid.png')

# Ground/foreground layers have the same shape at all tile joins; 2x the main speed.
front=Image.new('RGBA',(W,H));d=ImageDraw.Draw(front)
rect((0,172,W,179),(67,55,60));rect((0,172,W,174),(146,110,83));rect((0,175,W,179),(100,75,69))
for _ in range(110):
 x=r.randrange(0,W);y=r.randrange(172,180); d.line((x,y,x+r.randrange(1,5),y),fill=r.choice([(164,123,92),(122,97,78),(75,63,60)]))
for x in [15,80,144,208,279,345,397]:
 d.polygon([(x-5,173),(x-1,167),(x,172),(x+3,164),(x+3,173),(x+8,168),(x+5,174)],fill=(59,99,76))
 d.line((x,172,x+2,168),fill=(132,158,104))
front.save(P/'front.png')
# The Android renderer mirrors each 320 px half at runtime.
DEST = Path(__file__).resolve().parents[1] / 'androidApp/src/main/assets/featured_journey'
DEST.mkdir(parents=True, exist_ok=True)
meta = PngImagePlugin.PngInfo()
meta.add_text('Software', 'CodeRabbit procedural pixel art')
sky = Image.open(P/'sky.png').convert('RGBA')
sky.alpha_composite(Image.open(P/'cloud.png').convert('RGBA'))
sky.resize((320,132),Image.Resampling.NEAREST).save(DEST/'sky.png',pnginfo=meta,optimize=True)
far = Image.open(P/'far.png').convert('RGBA').resize((320,132),Image.Resampling.NEAREST)
front = Image.open(P/'front.png').convert('RGBA').resize((320,132),Image.Resampling.NEAREST)
for i in range(5):
 mid_view=mid.crop((i*W,0,(i+1)*W,H)).resize((320,132),Image.Resampling.NEAREST)
 for name,img in [('far',far),('mid',mid_view),('front',front)]:
  img.save(DEST/f'{i}_{name}.png',pnginfo=meta,optimize=True)
import json
names=['Casa junto ao lago','Metrópole neon','Castelo de Hyrule','Posto espacial no deserto','Reino dos cogumelos']
terrains=['lake','city','alpine','desert','meadow']
scenes=[dict(name=name,terrain=terrain,water=(terrain=='lake'),train=False,companion=None,chimneys=[])
        for name,terrain in zip(names,terrains)]
(DEST/'scenes.json').write_text(json.dumps({'provenance':'CodeRabbit original pixel art','scenes':scenes},ensure_ascii=False),encoding='utf-8')
print('Generated five detailed feature landscapes')
