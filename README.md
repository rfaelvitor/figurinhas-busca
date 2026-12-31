# Figurinhas

App Android que acha suas figurinhas favoritas do WhatsApp pelo que você lembra delas ("gato comendo", "aguardando o pix") e manda na conversa.

## Como funciona

1. O app se conecta ao WhatsApp como mais um aparelho, igual ao WhatsApp Web, e copia as favoritas. Depois disso, as novas entram sozinhas, com o app fechado
2. A busca roda no celular: texto, sinônimos e um modelo de significado. Com uma chave grátis do Gemini, a IA também descreve cada figurinha
3. As escolhidas vão pra dois pacotes de figurinhas no WhatsApp, "🔍 Busca" e "🔍 Busca GIF"

## Onde fica cada coisa

Em `app/src/main/java/br/rafael/figurinhas/`:

- `Sync.kt`: WhatsApp Web em segundo plano, conexão pelo número e cópia das favoritas
- `AutoConfirma.kt`: toca em "Atualizar" no WhatsApp e percebe quando uma figurinha é favoritada
- `Updater.kt`: procura versão nova uma vez por dia e instala com o app fechado
- `Backup.kt`: arquivo de backup no Drive, regravado toda semana
- `IA.kt` e `Store.kt`: descrições, índice e busca
- `Busca.kt`, `Sugerir.kt`, `Conectar.kt`, `Comecar.kt`, `Ajustes.kt`: as telas. `Tema.kt` tem as cores e `Comuns.kt` as peças repetidas

Em `tools/`: `testar.sh` e `telas.sh` rodam no emulador, `gerar_vetores.py` cria o modelo de busca e `preparar_pacote.py` monta o `dados.zip` a partir de uma pasta de figurinhas.

## Publicar

Todo push compila e testa num emulador do GitHub. No `main`, se passar, a versão sai em Releases e os celulares se atualizam sozinhos em até um dia.

A chave de assinatura fica nos secrets `ASSINATURA_B64` e `ASSINATURA_SENHA`. O `app/linhagem.bin` liga ela à chave antiga, pra quem já tinha o app não precisar desinstalar.

Figurinhas, índice e chaves não ficam no repositório.
