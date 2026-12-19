# Draws the launcher icon (192x192): dark tile, accent ring, chess knight.
import sys
from PIL import Image, ImageDraw, ImageFont
S = 192 * 4
img = Image.new("RGBA", (S, S), (0, 0, 0, 0))
d = ImageDraw.Draw(img)
d.rounded_rectangle([0, 0, S - 1, S - 1], radius=int(S * 0.22), fill=(14, 18, 22, 255))
d.ellipse([S*0.14, S*0.14, S*0.86, S*0.86], outline=(60, 207, 174, 255), width=int(S*0.035))
font = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf", int(S * 0.52))
glyph = "\u265E"
box = d.textbbox((0, 0), glyph, font=font)
w, h = box[2] - box[0], box[3] - box[1]
d.text(((S - w) / 2 - box[0], (S - h) / 2 - box[1] - S * 0.01), glyph, font=font, fill=(232, 237, 241, 255))
# small result bars bottom-right: a "live" hint
img = img.resize((192, 192), Image.LANCZOS)
img.save(sys.argv[1])
