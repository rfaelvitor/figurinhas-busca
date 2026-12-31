# monta docs/apresentacao.html com as fotos das telas e figurinhas de verdade
# as figurinhas sao favoritas pessoais: elas e a pagina pronta ficam fora do repositorio
# uso: python docs/montar.py <pasta dos prints> <figurinhas.zip>
import base64, datetime, glob, io, re, sys, zipfile
from PIL import Image

pasta, figs = sys.argv[1:3]
TELAS = {"busca": 21, "resultado": 22, "responder": 18, "codigo": 5, "buscando": 19, "ajustes": 23, "escuro": 26}
# print e pedaços do recorte (topo, base), no tamanho original
CORTES = {"c-busca": (22, 290, 700, 1180, 1510), "c-climas": (18, 690, 1412), "c-novas": (24, 120, 640), "c-atualiza": (29, 120, 640), "c-ia": (17, 290, 1010), "c-backup": (16, 500, 1010)}
TEXTOS = {
    "resumo": "falta o celular",
    "como-esta": "Versão nova no ar, testada em emulador. No celular, só a versão anterior foi usada, por uma pessoa.",
    "data": datetime.datetime.now().strftime("%d/%m/%Y às %H:%M"),
}

def uri(im, tipo, **op):
    b = io.BytesIO(); im.save(b, tipo, **op)
    return f"data:image/{tipo.lower()};base64," + base64.b64encode(b.getvalue()).decode()
def tela(n): return Image.open(glob.glob(f"{pasta}/{n:02d}_*.png")[0]).convert("RGB")
def img(m):
    if m[1] in TELAS: return uri(tela(TELAS[m[1]]).resize((585, 1300), Image.LANCZOS), "JPEG", quality=82)
    n, *ys = CORTES[m[1]]
    partes = [tela(n).crop((0, a, 1080, b)) for a, b in zip(ys[::2], ys[1::2])]
    im = Image.new("RGB", (1080, sum(p.height for p in partes)))
    y = 0
    for p in partes: im.paste(p, (0, y)); y += p.height
    return uri(im.resize((810, y * 3 // 4), Image.LANCZOS), "JPEG", quality=86)
z = zipfile.ZipFile(figs)
def abrir(n): return Image.open(io.BytesIO(z.read(next(a for a in z.namelist() if a.startswith(f"{n:03d}_")))))
def fig(n, lado): return uri(abrir(n).convert("RGBA").resize((lado, lado), Image.LANCZOS), "WEBP", quality=80)
# as animadas entram menores e com menos quadros, senao a pagina pesa demais
def anim(n, lado=144, maximo=16):
    im = abrir(n); salto = -(-im.n_frames // maximo); quadros, ms = [], 0
    for i in range(im.n_frames):
        im.seek(i); im.load(); ms += im.info.get("duration", 80)
        if i % salto == 0: quadros.append(im.convert("RGBA").resize((lado, lado), Image.LANCZOS))
    return uri(quadros[0], "WEBP", save_all=True, append_images=quadros[1:], duration=ms // len(quadros), loop=0, quality=45)

s = open("docs/apresentacao.modelo.html", encoding="utf-8").read()
s = re.sub(r"\{\{img:([\w-]+)\}\}", img, s)
s = re.sub(r"\{\{fig:(\d+)\}\}", lambda m: fig(int(m[1]), 284), s)
s = re.sub(r"\{\{mini:(\d+)\}\}", lambda m: fig(int(m[1]), 176), s)
s = re.sub(r"\{\{anim:(\d+)\}\}", lambda m: anim(int(m[1])), s)
s = re.sub(r"\{\{([\w-]+)\}\}", lambda m: TEXTOS[m[1]], s)
open("docs/apresentacao.html", "w", encoding="utf-8", newline="\n").write(s)
print(len(s) // 1024, "KB")
