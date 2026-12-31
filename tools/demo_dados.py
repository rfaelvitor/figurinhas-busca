# figurinhas de mentira pra testar as telas no emulador. os desenhos sao os emojis 3d da microsoft (licenca mit)
import io, json, sys, urllib.request, zipfile
from PIL import Image, ImageDraw, ImageFilter, ImageFont

DESENHOS = "https://raw.githubusercontent.com/microsoft/fluentui-emoji/main/assets/"
FONTE = "https://raw.githubusercontent.com/google/fonts/main/ofl/anton/Anton-Regular.ttf"

# desenho, legenda, o que a busca acha. a cada 4, uma animada
itens = [
    ("Smiling cat with heart-eyes+Pizza", "", "gato comendo pizza fome"),
    ("Dog face", "BOM DIA", "cachorro sorrindo bom dia"),
    ("Money with wings", "AGUARDANDO|O PIX", "aguardando pix dinheiro"),
    ("Weary cat", "SEGUNDOU", "gato cansado segunda feira trabalho"),
    ("Rolling on the floor laughing", "KKKKKK", "rindo risada"),
    ("Crying cat", "", "gato triste chorando"),
    ("Pouting cat", "JÁ FALEI", "gato bravo raiva"),
    ("Monkey", "", "macaco dancando festa"),
    ("Duck", "NEM LIGO", "pato indiferente nem ligo"),
    ("Skull", "MORRI", "caveira morri de rir"),
    ("Hot beverage", "SÓ DEPOIS|DO CAFÉ", "cafe manha acordar"),
    ("Smiling face with hearts", "", "amor carinho coracao"),
    ("Partying face", "SEXTOU", "sexta feira comemorando festa"),
    ("Face with raised eyebrow", "SEI...", "ironia debochado desconfiado"),
    ("Beach with umbrella", "FUI", "praia sol ferias tchau"),
    ("Birthday cake", "PARABÉNS", "bolo aniversario festa"),
    ("Cold face", "TÔ CONGELANDO", "frio inverno chuva"),
    ("Gorilla", "BORA TREINAR", "gorila academia treino musculo"),
    ("Exploding head", "COMO ASSIM?", "surpreso chocado espantado"),
    ("Frog", "É VERDADE", "sapo concordo ok joinha"),
    ("Smiling face with sunglasses", "", "oculos escuros estiloso"),
    ("Sloth", "JÁ VOU", "preguica devagar atrasado"),
    ("Sleeping face", "BOA NOITE", "dormir sono boa noite"),
    ("Ghost", "SUMI", "fantasma sumido tchau"),
]

def baixar(url): return io.BytesIO(urllib.request.urlopen(url.replace(" ", "%20")).read())
fonte = baixar(FONTE).getvalue()

def desenho(nome):
    arq = nome.lower().replace(" ", "_") + "_3d.png"
    return Image.open(baixar(f"{DESENHOS}{nome}/3D/{arq}")).convert("RGBA")

def montar(nomes, texto, giro=0):
    im = Image.new("RGBA", (512, 512), (0, 0, 0, 0))
    a, *outro = [desenho(n) for n in nomes.split("+")]
    tam = 400 if texto else 450
    a = a.resize((tam, tam), Image.LANCZOS).rotate(giro, Image.BICUBIC)
    im.alpha_composite(a, ((512 - tam) // 2, 8 if texto else 30))
    if outro: im.alpha_composite(outro[0].resize((230, 230), Image.LANCZOS), (270, 270))
    # a borda branca das figurinhas de verdade
    borda = im.getchannel("A").point(lambda v: 255 if v > 60 else 0).filter(ImageFilter.MaxFilter(17)).filter(ImageFilter.GaussianBlur(1.5))
    fundo = Image.new("RGBA", im.size, (255, 255, 255, 0)); fundo.putalpha(borda)
    fundo.alpha_composite(im)
    if texto:
        linhas = texto.replace("|", "\n"); d = ImageDraw.Draw(fundo); t = 128
        while True:
            f = ImageFont.truetype(io.BytesIO(fonte), t)
            cx = d.multiline_textbbox((256, 500), linhas, font=f, anchor="md", align="center", spacing=-22, stroke_width=9)
            if cx[2] - cx[0] <= 500 and cx[3] - cx[1] <= 230: break
            t -= 4
        d.multiline_text((256, 500), linhas, font=f, fill="white", anchor="md", align="center", spacing=-22, stroke_width=9, stroke_fill="#111")
    return fundo

z = zipfile.ZipFile(sys.argv[1], "w")
idx = []
for n, (nomes, texto, tags) in enumerate(itens, 1):
    b = io.BytesIO(); anim = n % 4 == 0
    if anim:
        q = [montar(nomes, texto, g) for g in (0, -9, 0, 9)]
        q[0].save(b, "WEBP", save_all=True, append_images=q[1:], duration=160, loop=0, quality=70)
    else:
        montar(nomes, texto).save(b, "WEBP", quality=80)
    arq = f"{n:03d}_{'a' if anim else 's'}.webp"
    z.writestr("stickers/" + arq, b.getvalue())
    idx.append({"n": n, "arquivo": arq, "animada": anim, "texto": texto.replace("|", " ").lower(), "tags": tags})
z.writestr("indice.json", json.dumps({"versao": 1, "itens": idx}, ensure_ascii=False))
z.close()
print(len(idx), "figurinhas de teste")
