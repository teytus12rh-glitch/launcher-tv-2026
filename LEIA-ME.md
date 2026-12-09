# Corrêa TV 1.2 – launcher leve para Android TV 5.1

Launcher feito do zero, só com o framework do Android (nenhuma biblioteca externa):
sem anúncios, sem rastreadores, sem recomendações.

## O que ele tem

- **Topo:** logo "Corrêa TV", hora, data completa e temperatura (Jacarezinho - PR).
- **Favoritos:** faixa com até 5 apps fixos.
- **Entradas:** HDMI 1, 2 e 3 (o HDMI 1 aparece como "Xbox Series S · HDMI 1") e um atalho para as Configurações da TV.
- **Grade:** todos os outros apps, em ordem alfabética (sem diferença entre maiúsculas e acentos).
- **Fundo:** degradê que muda de cor conforme o app selecionado.
- **Som** ao mudar de item.
- **Protetor de tela:** relógio grande depois de 15 minutos parado. Qualquer tecla ou toque sai. O volume continua funcionando.

### Segurar o OK em um app
Abre um menu: *Fixar/Remover dos favoritos*, *Ocultar este app*, *Detalhes do app*, *Desinstalar* e *Mostrar apps ocultos*.

## Correções da revisão 1.2

- Corrigido um erro de compilação: a versão anterior usava uma função que não existe no Android 5.1.
- Imagens dos apps agora são reduzidas antes de ir para a memória, para não estourar a RAM da TV.
- Fundo sólido na janela, para a tela não ser pintada duas vezes.
- A lista só é redesenhada quando a lista de apps muda de fato.
- Instalar ou remover vários apps seguidos recarrega a lista uma vez só.
- Ordem alfabética com acentos (Ç, É etc.) tratados corretamente.
- Fechar o launcher cancela tarefas pendentes, para não vazar memória.

> **Aviso honesto:** o código foi compilado contra o Android 5.1 (API 22), mas **o APK ainda não foi gerado nem testado em uma TV**. Pode precisar de ajustes no primeiro teste.

## 1. Gerar o APK (escolha UM caminho)

### Caminho A – sem instalar nada (GitHub Actions)
1. Crie uma conta grátis em github.com e um repositório novo (privado serve).
2. Envie TODO o conteúdo desta pasta para o repositório (inclusive a pasta `.github`).
3. Abra a aba **Actions** → **Gerar APK** → aguarde ~3 minutos.
4. Baixe **CorreaTV-APK** (um zip com o `app-release.apk`).

### Caminho B – Android Studio
1. Abra esta pasta como projeto.
2. Menu **Build → Build APK(s)** (variante `release`).
3. O APK fica em `app/build/outputs/apk/release/`.

## 2. Instalar na Philips

**Por pendrive:** copie o APK, instale um gerenciador de arquivos na TV (ex.: "X-plore") e abra o APK. Pode ser preciso ativar *Fontes desconhecidas*.

**Por ADB (rede):** ative a depuração ADB na TV, depois `adb connect IP_DA_TV` e `adb install app-release.apk`.

## 3. Usar como tela inicial

Aperte HOME e escolha **Corrêa TV** → *Sempre*. Se a Philips insistir na tela original, abra o Corrêa TV pela lista de apps.

## 4. Personalizar

No topo de `app/src/main/java/br/com/correatv/launcher/MainActivity.java`:
`MOSTRAR_CLIMA`, `CIDADE`, `LATITUDE`, `LONGITUDE`, `SOM_AO_NAVEGAR`, `MAX_FAVORITOS`, `XBOX_HDMI` e `PROTETOR_APOS_MS`.

Para ficar 100% offline: `MOSTRAR_CLIMA = false` e apague a linha `INTERNET` do `AndroidManifest.xml`.

## Limitações conhecidas

- **Trocar de entrada:** usa o recurso padrão do Android. Se aparecer "Não foi possível trocar de entrada", essa Philips não aceita e precisa de outro caminho.
- **Clima:** o Android 5.1 pode não aceitar os certificados HTTPS atuais. Se a temperatura não aparecer, o resto funciona normalmente.
- **Som:** só toca se os sons de navegação do sistema estiverem ativados.
