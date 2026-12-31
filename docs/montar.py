# monta docs/apresentacao.html com os prints do emulador e as figurinhas de exemplo
# uso: python docs/montar.py <pasta dos prints> <demo.zip>
import base64, datetime, glob, io, re, sys, zipfile
from PIL import Image

pasta, demo = sys.argv[1:3]
TELAS = {"busca": 21, "resultado": 22, "responder": 18, "codigo": 5, "buscando": 19, "ajustes": 23, "escuro": 26}
# print, topo e base do recorte, no tamanho original
CORTES = {"c-busca": (22, 1190, 1510), "c-climas": (18, 690, 1432), "c-novas": (24, 120, 300), "c-atualiza": (0, 120, 300), "c-ia": (23, 925, 1140), "c-backup": (16, 610, 1010)}
FIGS = {"gato": 1, "pix": 3, "segundou": 4, "sei": 14, "javou": 22, "sumi": 24}
TEXTOS = {
    "resumo": "falta o celular",
    "como-esta": "Versão nova pronta e testada em emulador. No celular, só a versão anterior foi usada, por uma pessoa.",
    "data": datetime.datetime.now().strftime("%d/%m/%Y às %H:%M"),
}

def uri(im, tipo, **op):
    b = io.BytesIO(); im.save(b, tipo, **op)
    return f"data:image/{tipo.lower()};base64," + base64.b64encode(b.getvalue()).decode()
def tela(n): return Image.open(glob.glob(f"{pasta}/{n:02d}_*.png")[0]).convert("RGB")
def img(m):
    if m[1] in TELAS: return uri(tela(TELAS[m[1]]).resize((585, 1300), Image.LANCZOS), "JPEG", quality=82)
    n, y0, y1 = CORTES[m[1]]
    return uri(tela(n).crop((0, y0, 1080, y1)).resize((810, (y1 - y0) * 3 // 4), Image.LANCZOS), "JPEG", quality=86)
z = zipfile.ZipFile(demo)
def fig(m):
    arq = next(a for a in z.namelist() if a.startswith(f"stickers/{FIGS[m[1]]:03d}_"))
    return uri(Image.open(io.BytesIO(z.read(arq))).convert("RGBA").resize((284, 284), Image.LANCZOS), "WEBP", quality=82)

s = open("docs/apresentacao.modelo.html", encoding="utf-8").read()
s = re.sub(r"\{\{img:([\w-]+)\}\}", img, s)
s = re.sub(r"\{\{fig:([\w-]+)\}\}", fig, s)
s = re.sub(r"\{\{([\w-]+)\}\}", lambda m: TEXTOS[m[1]], s)
open("docs/apresentacao.html", "w", encoding="utf-8", newline="\n").write(s)
print(len(s) // 1024, "KB")
