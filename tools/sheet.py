# Screenshots next to each other, to compare with the design. Usage: python tools/sheet.py home.webp today-day today-evening
# Names with .webp come from docs/design/shots, the others from the last test run. Result: android/app/build/shots/sheet.png
import os, sys
from PIL import Image
root = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..')
shots = os.path.join(root, 'android/app/build/shots')
ims = [Image.open(os.path.join(root, 'docs/design/shots', n) if n.endswith('.webp') else os.path.join(shots, n + '.png')).convert('RGB') for n in sys.argv[1:]]
ims = [i.resize((412, round(i.height * 412 / i.width)), Image.LANCZOS) for i in ims]
out = Image.new('RGB', (422 * len(ims), max(i.height for i in ims)), 'white')
for k, i in enumerate(ims): out.paste(i, (422 * k, 0))
out.save(os.path.join(shots, 'sheet.png'))
