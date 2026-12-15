"""Use the reference GIF walk cycle and draw the sit/step/climb strips."""
import math
from pathlib import Path
from PIL import Image, ImageDraw, PngImagePlugin

root = Path(__file__).resolve().parents[1] / 'androidApp/src/main/assets'
atlas = Image.new('RGBA', (24 * 12, 32 * 5))
# Keep the face and ponytail from the established lead sprite.
reference = Image.open(root / 'pop_journey/walker.png').convert('RGBA')
head = reference.crop((0, 0, 17, 11))
ink, skin, shirt, stripe, shorts = '#3b3038', '#e8ac8a', '#ece7c9', '#6da58a', '#4c4152'

def actor(mode, n):
    im = Image.new('RGBA', (24, 32))
    d = ImageDraw.Draw(im)
    def limb(points, color, width=3):
        d.line(points, ink, width=width+2)
        d.line(points, color, width=width)
    def shoe(x, y, tone):
        d.polygon([(x-2,y-2),(x+1,y-2),(x+3,y-1),(x+3,y),(x-2,y)], fill=tone)
        d.line((x-2,y,x+3,y),'#d9c4b4')
    t = n / 11
    shoulder_x, hip_x, hip_y = 11, 11, 22
    if mode == 'walk':
        # This contact-to-contact cycle uses the first half of the isolated GIF
        # sheet. The second half is another pass; appending it changes cadence.
        im.alpha_composite(reference.crop((17*n,0,17*(n+1),26)), (3,6))
        return im
    if mode == 'sit':
        hip_y = 22 + round(2 * t)
        shoulder_x, hip_x = 11 + round(2*math.sin(t*math.pi)), 11
        legs = [(11 + round(5*t),31), (13 + round(5*t),31)]
        bob, reach = round(2*t), round(4*t)
    else:
        height = {'bus':8,'car':4,'train':11}[mode]
        lift = round(t * height)
        hip_y = 22-lift
        shoulder_x, hip_x = 11+round(3*t), 11+round(2*t)
        legs = [(9+round(4*t),31-lift), (14+round(4*t),31-lift-round(math.sin(t*math.pi)*6))]
        bob, reach = -lift, 3+round(3*t)

    def draw_leg(i, tone, shoe_tone):
        x,y = legs[i]
        knee = (round((hip_x+x)/2) + (3 if mode=='sit' else 1), (hip_y+y)//2)
        limb([(hip_x+i*2,hip_y), knee, (x,y-1)], tone)
        d.line((x-1,y-3,x+1,y-3), '#e8e0d5')
        shoe(x,y,shoe_tone)

    sy = 15+bob
    limb([(shoulder_x,sy),(shoulder_x+1-reach//2,sy+4),(shoulder_x-reach,sy+6)], '#b97865',2)
    draw_leg(0, '#b77f6d','#82535a')
    draw_leg(1, skin,'#aa6365')
    d.polygon([(hip_x-3,hip_y-3),(hip_x+4,hip_y-3),(hip_x+5,hip_y+2),(hip_x-3,hip_y+2)],shorts,outline=ink)
    d.polygon([(shoulder_x-2,sy-3),(shoulder_x+3,sy-3),(shoulder_x+4,sy+1),
               (hip_x+3,hip_y-3),(hip_x-3,hip_y-3),(shoulder_x-3,sy+1)],shirt,outline=ink)
    d.line((shoulder_x-2,sy,shoulder_x+3,sy),stripe,2)
    d.line((hip_x-2,hip_y-4,hip_x+3,hip_y-4),stripe)
    limb([(shoulder_x+2,sy),(shoulder_x+2+reach//2,sy+4),(shoulder_x+1+reach,sy+6)],skin,2)
    d.line((shoulder_x+1,sy-1,shoulder_x+2,sy+1),stripe,2)
    im.alpha_composite(head, (shoulder_x-8, max(0,sy-11)))
    return im

for row, mode in enumerate(['walk','sit','bus','car','train']):
    for pose in range(12):
        atlas.alpha_composite(actor(mode,pose), (pose*24,row*32))
meta = PngImagePlugin.PngInfo()
meta.add_text('Software','CodeRabbit · provided GIF walk cycle and original action poses')
atlas.save(root / 'journey_cast/chihiro_actions.png', pnginfo=meta)
