"""Draw the journey cast's four movement poses and seated pose as PNG sheets."""
from pathlib import Path
from PIL import Image, ImageDraw, PngImagePlugin

root = Path(__file__).resolve().parents[1] / 'androidApp/src/main/assets/journey_cast'
root.mkdir(exist_ok=True)
meta = PngImagePlugin.PngInfo()
meta.add_text('Software', 'CodeRabbit · LumeTela pixel illustrations')
ink = '#2d2639'
cream = '#f8edce'

def draw(kind, frame):
    im = Image.new('RGBA', (26, 28))
    d = ImageDraw.Draw(im)
    seated = frame == 4
    step = [0, 2, 0, -2, 0][frame]
    def poly(points, color, outline=ink):
        d.polygon(points, color, outline)
    def box(a, b, c, e, color):
        d.rectangle((a,b,c,e), color)
    def eyes(x,y):
        d.point((x,y), ink)
        d.point((x+3,y), ink)

    if kind in ('haku', 'lin'):
        haku = kind == 'haku'
        top = '#eee7c9' if haku else '#cf8198'
        bottom = '#547fa0' if haku else '#4d7393'
        y = 3 if seated else 1
        poly([(7,y+1),(13,y),(18,y+3),(17,y+10),(8,y+12),(6,y+6)], '#2d554b' if haku else '#492e3d')
        poly([(11,y+4),(17,y+4),(17,y+6),(19,y+7),(17,y+9),(11,y+9)], '#ecc19b')
        d.point((16,y+6),ink)
        if not haku:
            box(5,y+4,8,y+13,'#492e3d')
            box(6,y+6,8,y+7,'#e3aa77')
        poly([(8,11+y),(15,10+y),(18,16+y),(16,20+y),(8,20+y)], top)
        box(8,17+y,16,18+y,bottom)
        d.line((14,12+y,16-step,17+y), '#ecc19b', 2)
        if seated:
            poly([(8,20),(19,20),(21,23),(20,26),(17,26),(17,24),(8,24)], bottom)
        else:
            for x, dx in ((9,step),(14,-step)):
                d.line((x,20,x+dx,25), bottom, 3)
                box(x+dx,25,x+dx+3,26,ink)
    elif kind == 'no_face':
        poly([(6,26),(7,9),(10,3),(16,2),(20,6),(20,14),(23,26),(16,24),(11,26)], '#322c42')
        d.ellipse((11,4,19,15), fill='#f2e8df')
        eyes(13,8)
        box(13,10,13,11,'#776188')
        box(16,10,16,11,'#776188')
        box(14,13,16,13,ink)
    elif kind == 'dragon':
        y = 13 + abs(step)
        d.line([(1,y+7),(6,y+4),(9,y-2),(13,y-3),(16,y),(21,y-4)], '#358a76', 5)
        d.line([(2,y+8),(7,y+5),(10,y),(13,y-1),(16,y+1),(21,y-3)],cream,3)
        poly([(17,y-5),(22,y-7),(24,y-3),(25,y-2),(19,y)],cream)
        d.line((21,y-6,22,y-10),'#a9d499')
        d.point((22,y-4),ink)
        d.line((24,y-2,25,y+3),'#a4c8a0')
    elif kind == 'boh':
        d.ellipse((5,2,21,16), '#f2bc9d', outline=ink)
        eyes(16,8)
        d.arc((11,3,16,6),180,350,ink)
        poly([(7,14),(18,13),(22,21),(20,26),(7,26),(4,22)], '#e48284')
        box(11,17,16,21,'#f3dbb1')
        if not seated:
            box(8+step,25,12+step,26,'#f2bc9d')
            box(17-step,25,21-step,26,'#f2bc9d')
    elif kind == 'mouse_bird':
        d.ellipse((5,20,19,26),'#8f858e',outline=ink)
        d.ellipse((13,17,22,25),'#afa1a9',outline=ink)
        d.ellipse((13,16,16,19),'#ebb0b3')
        d.point((19,20),ink)
        d.line((6,23,2+step,21),'#d1a0a3')
        y = 10 + step
        d.ellipse((9,y,17,y+5),'#292837')
        poly([(8,y+1+step),(15,y+2),(10,y+4)],'#5c5770')
        box(16,y+2,18,y+2,'#dfb782')
    elif kind in ('soot','kashira'):
        heads = kind == 'kashira'
        for i in range(3 if heads else 4):
            x = 1 + i * (8 if heads else 6)
            y = (18 if heads else 20) - (0 if seated else abs(step)*2) - (i%2)
            d.ellipse((x,y,x+(7 if heads else 5),y+7),'#6d9b69' if heads else '#282635',outline=ink)
            if not heads:
                for u,v in [(-1,2),(1,-1),(4,-1),(5,6),(0,8)]:
                    d.point((x+u,y+v),ink)
            box(x+2,y+3,x+2,y+4,cream)
            box(x+4,y+3,x+4,y+4,cream)
    elif kind == 'radish':
        poly([(4,24),(6,14),(8,8),(17,8),(21,16),(23,25),(17,26),(12,25),(7,26)], '#efe8d7')
        poly([(6,9),(10,4),(18,4),(20,9),(16,11),(7,11)], '#ae4d50')
        d.line((9,7,18,7),'#d98772',2)
        eyes(14,13)
        d.line((7,15,6,21),'#c7bec0',2)
        box(8+step,25,11+step,26,'#b9aab0')
    elif kind == 'kamaji':
        poly([(7,20),(11,10),(16,10),(21,24),(9,25)], '#635147')
        d.ellipse((11,4,20,13),'#cc9975',outline=ink)
        d.line((10,8,21,8),ink,2)
        poly([(11,10),(16,11),(22,10),(20,14),(11,13)], '#c6c4af')
        for y in (13,16,19):
            d.line([(11,y),(6,y+3),(3,y+step)],'#ad7e5b',2)
            d.line([(18,y),(22,y+2),(24,y-step)],'#ad7e5b',2)
        d.line((24,16+step,24,25), '#b08d6d',2)
    return im

for kind in ['no_face','haku','dragon','boh','mouse_bird','soot','lin','kashira','radish','kamaji']:
    sheet = Image.new('RGBA', (26*5, 28))
    for frame in range(5):
        sheet.alpha_composite(draw(kind, frame), (26*frame, 0))
    sheet.save(root / (kind + '.png'), pnginfo=meta)
