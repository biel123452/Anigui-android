<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:ad5f4222c96215f3480c5218d8fd23d45be3a81fddd18f634110cd221f52f76a -->

# AniGUI para Android

Cliente Android independente em Kotlin, Jetpack Compose e Material 3. A base é o código-fonte do AniGUI Android 1.1.0 compartilhado no Manus. A versão 1.2.0 incorpora os recursos do protótipo AniGUI Web.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:04b2d52c2aa1989823e45d5dbdf657f41e85356ec92d07df286566cfb75b0990 -->

- **Catálogo e Minha Lista:** busca, filtros, sinopses, episódios, status e progresso salvo no dispositivo. O catálogo público apresenta recomendações; os vídeos vêm do Acervo ou da ponte configurada.

<!-- /coderabbit-ai-generated:v1 -->
- **Acervo:** login Discord, busca e favoritos do Anitsu, com sessão cifrada pelo Android Keystore. Os downloads do Android podem ser reproduzidos offline ou removidos pela tela Downloads.
- **Playlists:** crie filas com episódios, arquivos do Anitsu ou URLs HTTPS. Importe e exporte M3U/M3U8 pelo seletor de arquivos. A exportação inclui somente links reproduzíveis sem a sessão do Anitsu.
- **Player:** MP4 e outros formatos compatíveis, HLS, velocidade, anterior/próximo, avanço de 85 segundos, teatro, tela cheia, faixas de áudio e legendas quando disponíveis. Players externos podem abrir URLs públicas e arquivos locais. Para um vídeo autenticado, baixe o arquivo primeiro.
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:75a7670b210c6a1799fb961fe2e955a2891e0c18ff57eef07dc1c893defd592d -->

- **Ajustes:** temas Sistema, Claro, Escuro e AMOLED, seis cores, feedback tátil e modo econômico. A ponte Rust opcional usa `GET /health` e `/stream/{id}/{episodio}.mp4` sob a URL base informada. Use HTTPS com certificado válido; a ponte e o player mantêm o bloqueio a HTTP sem TLS.

<!-- /coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:cefd9139323d2d892ae7402f597dbf16fe2aa3bc74be502d69cf587addc34fe4 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:bea733cec5c0b7f5e2f8af74286c955379425242d38ea70f6d7adb8851df5b83 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:d2ee7fa6d518d61cdd619d4e51c62a5b291dd1d8567a4e1f9748af64b08a0925 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:ab7ea2c94be124a818a62e8266177fb366544bb302a61d89f130f79364c7cefd -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:9719e874a391b1049c591a36696f885d1d7176ca84c949fda9a674224fc23b53 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:93522ddad20655c835b493ed6bbba03725afc173bbb9f65dcdde3bef83b3b0a1 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:27ccdf32feff3f80a73cdc682643b6e8fcf63608e496cc370465334e9f399a90 -->

## Descobrir animes no Catálogo e no Acervo

- **Catálogo:** veja os títulos em alta no AniList. Abra uma ficha para ver capa, sinopse, títulos alternativos e trailer quando disponível. O link MyAnimeList usa o ID correspondente fornecido pelo AniList.
- **Acervo:** toque em **Buscar no Acervo** dentro de qualquer pasta. A busca combina resultados do Acervo conectado com fichas públicas e tenta localizar versões pelo nome original. Exemplo: *A Viagem de Chihiro* também encontra a pasta *Sen to Chihiro no*. A ficha permite abrir a pasta, a versão ou um vídeo localizado.
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:6f86e32f76ad803cac9cf929565a7d0bffed2c661cd3092907bbbdc06a0483cb -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:eec4a1a7d457f6c758252b80526f3c2299195238ee330ac2d55e473c41ab5517 -->

- Os termos consultados no AniList são nomes públicos de títulos. Cookies do Acervo, caminhos e nomes com extensões reconhecidas de vídeo, áudio ou legenda não são enviados ao AniList. A Minha Lista continua disponível se o catálogo público estiver indisponível. A sinopse pode aparecer no idioma fornecido pela fonte.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:a873368d8767ef25e99ac9674cb13b5554dc8e35c863c0097309507d56379971 -->

## Minha Lista e Continue assistindo

Toque em **Quero assistir** numa ficha do Catálogo ou abra **Minha Lista · Salvar ou editar progresso** numa pasta de anime do Acervo. Também é possível adicionar um título manualmente, mesmo sem internet. Escolha o status e marque episódios individualmente ou em sequência. Os registros da versão anterior são preservados.

O painel **Continue assistindo** substitui a antiga seleção de demonstrações. O player do celular salva a posição de arquivos associados a um título da Minha Lista e volta ao mesmo arquivo ao retomar. Quando o episódio é identificado com segurança, terminar o vídeo marca esse episódio como visto; arquivos sem numeração clara podem ser marcados manualmente. A transmissão para TV permite marcar o progresso pela Minha Lista. Os dados ficam no dispositivo; sair do Acervo remove as referências privadas aos arquivos, mantendo os episódios marcados.

<!-- /coderabbit-ai-generated:v1 -->

## Estúdio de TV

1. Coloque a TV e o celular no mesmo Wi-Fi. Escolha um vídeo e toque em **No celular** ou **Na TV**. Para escolher um arquivo do aparelho, use **Mais → Estúdio de TV**.
2. Escolha **Leve (até 720p)**, **Equilibrado (até 1080p)**, **Alta qualidade (resolução da fonte)**, **Personalizado** ou **Original**.
3. Se for converter, escolha a faixa de áudio e uma legenda embutida ou em arquivo ASS, SSA, SRT ou VTT. É possível ajustar resolução, taxa de vídeo, limite de quadros e taxa de áudio, e pedir uma cópia MP4.
4. Inicie e digite no navegador da TV o endereço que aparece no celular, como `http://192.168.1.42:8766`. Use o mesmo endereço nas próximas sessões enquanto o IP do celular na rede não mudar. O modo HLS publica trechos de aproximadamente dois segundos durante a conversão; ao terminar, o app confere se a transmissão cobre a duração do vídeo e a página passa a oferecer a lista completa. Use **Baixar MP4** para guardar uma cópia, se solicitada. **Encerrar sessão de TV** fecha o link e apaga os arquivos temporários.

O modo **Original** envia o arquivo sem alterar seus bytes e requer que a TV suporte seus codecs. Gravar a legenda nos pixels exige recodificar, mesmo na resolução da fonte. O perfil **Alta qualidade** usa até 60 fps, taxa de vídeo de 15 Mb/s e mantém a resolução quando o encoder aceita. O perfil de conversão usa o encoder H.264 do Android e produz áudio AAC estéreo quando selecionado. Se escolher **Gravar na imagem**, uma legenda de texto embutida pode exigir a leitura inicial de todo o arquivo para preservar a formatação; a conversão segue numa única sessão, sem a emenda após seis segundos. Usar uma legenda separada ou um vídeo já baixado reduz o trabalho da rede. A velocidade de conversão depende do aparelho e do vídeo. O Estúdio exige Android de 64 bits e um Wi-Fi IPv4 privado; a navegação normal do app continua disponível nas variantes de 32 bits.

Para começar mais cedo com uma faixa de texto embutida, escolha **Legenda na TV**. O vídeo e a legenda em WebVTT são publicados à medida que são convertidos, sem ler a faixa inteira antes de começar. O navegador desenha a legenda: fontes, efeitos e desenhos de ASS podem não aparecer, e uma cópia MP4 gerada nesse modo sai sem legenda. Faixas de imagem, como PGS, usam o modo que grava na imagem.

Para verificar a nuvem sem login, use **Mais → Estúdio de TV → Testar com vídeo da nuvem**. O teste abre o [trailer público de Sintel](https://media.w3.org/2010/05/sintel/trailer.mp4), da Blender Foundation. Quando a origem aceita pedidos de trechos, o telefone lê o arquivo conforme a conversão avança, e a TV recebe apenas a saída local. Se a origem exige baixar o arquivo inteiro, o AniGUI faz uma cópia temporária antes de converter; essa cópia é limitada pelo espaço livre e pelo teto de cache da sessão.

A TV acessa o servidor HTTP pelo IP do celular na porta 8766. Qualquer aparelho na mesma rede pode abrir a sessão enquanto ela estiver ativa; use uma rede de confiança e encerre a transmissão ao terminar. A transmissão funciona pelo navegador e não usa descoberta DLNA. A Samsung S90C e codecs em aparelhos físicos ainda precisam de validação. Se a transmissão falhar e houver outro player ao vivo disponível, a página oferece a opção de trocar. O botão **Usar MP4 pronto** continua disponível após a conversão, se a cópia tiver sido ativada.

O motor de transcodificação usa [FFmpegKit Video 8.1.9, LGPL](https://github.com/ffmpegkit-maintained/ffmpeg/blob/main/docs/CORRESPONDING-SOURCE.md) e a página local inclui [hls.js 1.7.4, Apache 2.0](https://github.com/video-dev/hls.js/tree/v1.7.4). A licença do hls.js acompanha os arquivos da página.

## Compilar

Requer JDK 17 e Android SDK Platform 36. Use o Gradle Wrapper do projeto:

```sh
ANIGUI_TEST_FFMPEG=/usr/bin/ffmpeg ./gradlew :androidApp:testDebugUnitTest :androidApp:lintDebug :androidApp:assemblePreview
```

O teste de mídia usa FFmpeg no computador quando `ANIGUI_TEST_FFMPEG` é definido. Os APKs de teste assinados ficam em `androidApp/build/outputs/apk/preview/`; escolha `arm64-v8a` para a maioria dos celulares. A variante preview instala junto da versão de produção e pode atualizar a variante debug se ambas usarem a mesma chave de teste. Para detalhes do Discord e da versão original, veja [a documentação do Android 1.1.0](androidApp/README.md).

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->


<!-- /coderabbit-ai-generated:v1 -->
