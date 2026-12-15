"""Generate original LumeTela sprites on the same pixel grid as the journey."""
from pathlib import Path
from PIL import Image, ImageDraw, PngImagePlugin

out = Path(__file__).resolve().parents[1] / 'androidApp/src/main/assets/journey_vehicles'
out.mkdir(exist_ok=True)
meta = PngImagePlugin.PngInfo()
meta.add_text('Software', 'CodeRabbit · original pixel artwork')
ink = '#282334'
gold = '#ffd894'
glass = '#567884'

def sprite(name, size, paint):
    im = Image.new('RGBA', size)
    paint(ImageDraw.Draw(im))
    im.save(out / (name + '.png'), pnginfo=meta)

def rail(d):
    d.polygon([(0,35),(1,14),(8,8),(119,8),(130,12),(135,20),(135,36),(128,39),(5,39)],ink)
    d.polygon([(3,34),(4,16),(11,11),(121,11),(130,15),(132,22),(131,34),(127,36),(8,36)],'#773b44')
    d.line([(8,11),(120,11),(129,15)],'#c79078',2)
    d.line((4,30,131,30),'#e1b98d',3)
    d.line((8,34,128,34),'#a65b56')
    d.line([(41,8),(49,2),(62,8),(53,2),(45,2)],'#ab968f')
    d.line((43,1,58,1),ink)
    for x in [10,28,46,64,82,100,118]:
        d.rounded_rectangle((x,15,x+13,27),radius=2,fill=ink)
        d.rounded_rectangle((x+1,16,x+12,26),radius=1,fill=gold)
        d.line((x+2,17,x+11,17),'#fff0b6')
        d.line((x+10,20,x+10,25),'#d6a475')
    d.line((25,14,25,35),ink)
    d.line((6,37,129,37),'#51414c')

def bus(d):
    d.polygon([(1,28),(2,11),(10,5),(83,5),(93,11),(98,24),(98,35),(3,35)],ink)
    d.polygon([(3,30),(5,12),(12,7),(82,7),(91,12),(96,25),(95,32),(5,32)],'#a46658')
    d.line((8,12,87,12),'#f4d2ab',3)
    d.line((5,25,96,25),'#f9dbb2',4)
    for x in [9,24,39,54,69,84]:
        d.rounded_rectangle((x,14,x+11,23),2,fill=ink)
        d.rectangle((x+1,15,x+10,22),fill=glass)
        d.line((x+2,21,x+7,16),'#96bfc0')
    d.line((81,15,81,32),ink)
    d.line((5,31,94,31),'#c3a89a')
    d.line((94,26,97,26),gold,2)

def car(d):
    d.polygon([(0,23),(3,17),(17,14),(32,13),(42,15),(47,8),(52,9),(60,14),(75,15),(83,18),(86,24),(82,29),(4,29)],ink)
    d.polygon([(3,23),(6,19),(30,16),(53,17),(72,16),(82,20),(83,25),(79,27),(5,27)],'#a7283d')
    d.polygon([(4,22),(20,18),(32,18),(42,20),(79,19),(82,22)],'#de4e54')
    d.line([(45,15),(48,9),(52,10),(57,15)],'#acccca')
    d.line((79,16,82,16),gold,2)
    d.line((4,24,82,24),'#ef7d6b')
    d.line((24,26,67,26),'#691b36')
    for x in range(34,63,4):
        d.line((x,23,x+2,23),'#7e253b')

def shelter(d):
    d.polygon([(1,12),(12,2),(46,4),(59,12),(57,15),(3,15)],ink)
    d.polygon([(6,11),(13,4),(43,6),(54,11)],'#a16857')
    for x in range(12,49,6):
        d.line((x,6,x+5,11),'#d2946f')
    d.line((5,15,5,43),ink,3)
    d.line((54,15,54,43),ink,3)
    d.rectangle((8,16,51,36),fill=(107,155,167,96),outline='#677c83')
    d.line((15,32,29,17),'#b7cdc8')
    d.line((27,33,42,18),'#b7cdc8')
    d.line((11,34,49,34),'#a77651',3)
    d.line((12,38,49,38),'#cc9a65',2)
    d.line((14,39,14,43),ink,2)
    d.line((47,39,47,43),ink,2)
    d.line((11,15,11,21),'#473943')
    d.rounded_rectangle((8,21,14,28),2,fill=gold,outline='#674454')
    d.line((64,15,64,43),ink,2)
    d.ellipse((59,7,69,17),fill='#5b8991',outline=ink)
    d.line((61,12,67,12),'#efdfac',2)

def station(d):
    shelter(d)
    d.line((0,43,71,43),'#c2a48d',2)
    d.line((1,44,70,44),'#5a5965')
    d.rectangle((24,18,42,24),fill='#b88962',outline=ink)
    d.line((27,21,39,21),gold)

for name,size,paint in [('train',(136,40),rail),('bus',(100,36),bus),('car',(88,30),car),
                        ('shelter',(72,45),shelter),('station',(72,45),station)]:
    sprite(name,size,paint)

def catbus(d):
    bus(d)
    d.polygon([(3,16),(7,8),(14,1),(20,7),(82,7),(88,1),(95,10),(98,22),(96,34),(3,34)],outline=ink,fill='#9e633e')
    for x in range(9,92,15):
        d.polygon([(x,8),(x+5,9),(x+3,16),(x-1,18)],'#653f3f')
    for x in [9,24,39,54,69]:
        d.rounded_rectangle((x,17,x+11,26),2,fill=ink)
        d.rectangle((x+1,18,x+10,24),fill='#f4ba68')
    d.ellipse((88,14,96,21),fill='#ffeb99')
    d.line((92,16,92,19),ink)
    d.polygon([(87,25),(97,24),(96,29),(91,30)],fill='#fff0b6',outline=ink)

def rival(d):
    car(d)
    # angular stainless body and raised gull-wing door
    d.polygon([(4,23),(19,16),(35,13),(54,13),(68,17),(83,20),(83,27),(5,27)],fill='#aeb9bd',outline=ink)
    d.line([(5,22),(28,17),(56,17),(80,21)],'#e2ece5',2)
    d.polygon([(33,16),(42,7),(62,8),(58,14),(47,15)],fill='#6a7e8a',outline=ink)
    for x in [17,68]:
        d.ellipse((x-5,22,x+5,32),fill=ink)
        d.ellipse((x-2,25,x+2,29),fill='#e0d5cb')
    d.point((81,21),'#fff3a5')

sprite('catbus',(100,36),catbus)
sprite('rival',(88,34),rival)
