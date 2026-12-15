<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:17b4ab8d0db556f6adbfdbd72085fcb5b9f9c25b766ac2e37b183b17a1672f1b -->

# LumeTela para Android

LumeTela é um aplicativo Android em Kotlin e Jetpack Compose para organizar sua lista de animes, reproduzir vídeos e transmitir para a TV. A mudança de nome e ícone preserva os dados quando a instalação é atualizada com o mesmo pacote e assinatura.

<!-- /coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:04b2d52c2aa1989823e45d5dbdf657f41e85356ec92d07df286566cfb75b0990 -->

- **Catálogo e Minha Lista:** busca, filtros, sinopses, episódios, status e progresso salvo no dispositivo. O catálogo público apresenta recomendações; os vídeos vêm do Acervo ou da ponte configurada.

<!-- /coderabbit-ai-generated:v1 -->
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:763ddece664254b355006db2860a09529b3c6ecdda9c327b669cd909773d2b93 -->

- **Acervo:** login Discord, busca e favoritos do Anitsu, com sessão cifrada pelo Android Keystore. Os downloads do Android podem ser reproduzidos offline ou removidos pela tela Downloads. Se o login informar que não conseguiu conectar ao serviço, tente novamente em outra rede (por exemplo, dados móveis). O Catálogo e a Minha Lista continuam disponíveis.

<!-- /coderabbit-ai-generated:v1 -->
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

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:7c9a66b5c4a2ba70164f1971f647f0df10146e84d317eaa2c86fdf3172288f40 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:51f09acbff24765c64c8252be97b09c37e32e7a07e2a33dc814885cb7866419c -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:6cb50b2535e24fe221d5f149a60b9c408101cf91b9c9d19036321850bb628b18 -->

## Real-Debrid

A aba **Debrid** conecta uma conta Real-Debrid por API Token privado. Obtenha o token na página oficial indicada pelo aplicativo; ele é criptografado no aparelho com o Android Keystore. **Sair** remove o token localmente, sem excluir os arquivos da conta.

A biblioteca mostra torrents e downloads da conta, com busca nos itens carregados e paginação. Use **+ Magnet** para adicionar um magnet, selecione os arquivos e acompanhe o preparo. Use **Abrir link** para solicitar ao Real-Debrid um link direto de um arquivo hospedado. Para assistir, abra um vídeo pronto e escolha **No celular** ou **Na TV**. O serviço pode exigir uma assinatura ativa, e formatos incompatíveis com o aparelho podem precisar de conversão.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:997e88d3a0c9fc544239b5f2a9fd78b25c8f4629cdcdc1af5e75b8408b3c1727 -->

Em **Minha nuvem**, a aba mostra a biblioteca da conta Real-Debrid. Em **Descobrir**, consulte as coleções públicas do [Cinemeta](https://v3-cinemeta.strem.io/manifest.json), com busca, fichas e temporadas.

Para assistir de **Descobrir**:

1. Na [configuração oficial do Torrentio](https://torrentio.strem.fun/), selecione **Real-Debrid**, informe a chave e copie o link de instalação.
2. No LumeTela, abra **Debrid → Descobrir → Configurar** e cole o link completo. Ele contém a chave: mantenha-o privado. A configuração é armazenada com criptografia e pode ser removida pelo botão **Torrentio**.
3. Abra um filme ou episódio, escolha uma fonte pronta do Real-Debrid e toque em **Escolher onde assistir → Na TV**. O Estúdio de TV recebe o endereço do vídeo e oferece Site local e DLNA conforme o perfil selecionado.

As coleções são públicas; a integração não sincroniza contas ou bibliotecas do Stremio. Use fontes de conteúdo que você tem direito de reproduzir.

<!-- /coderabbit-ai-generated:v1 -->

## Estúdio de TV

<!-- /coderabbit-ai-generated:v1 -->

1. Coloque a TV e o celular no mesmo Wi-Fi. Escolha um vídeo e toque em **Na TV** ou abra **Mais → Estúdio de TV** para selecionar um arquivo do aparelho.
2. Escolha **Site local** ou **DLNA** e selecione um perfil. Nos perfis de conversão você pode escolher o áudio, uma legenda e a qualidade.
3. Toque em **Encerrar sessão de TV** ao terminar. Isso tira o vídeo da rede e apaga os arquivos temporários.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:a70cb61efa748b155c20c6e7d35f174301d7c4d122f7d3d1931efb49c9f5f16a -->

| Modo | Onde abrir | Quando começa |
| --- | --- | --- |
| **Site local** | Navegador da TV, no endereço do celular (por exemplo, `http://192.168.1.42:8766`) | O vídeo pode começar enquanto o celular converte; o endereço é o mesmo enquanto o IP não mudar. |
| **DLNA** | Menu de fontes, mídia ou rede da TV. Selecione **LumeTela TV** e depois o vídeo. | O original vai direto após a leitura da fonte. Nos perfis de conversão, a TV recebe vídeo assim que os primeiros trechos são gerados. |

Em **DLNA**, o LumeTela disponibiliza somente o vídeo selecionado. A reprodução é iniciada na TV. O perfil **Leve** envia H.264 até 720p em um fluxo MPEG-TS, com AAC estéreo quando houver áudio. A legenda escolhida é gravada na imagem; faixas com muitos efeitos podem atrasar o início. A TV precisa aceitar MPEG-TS contínuo por DLNA. O fluxo convertido via DLNA reproduz em sequência, sem avanço ou retrocesso. Se **LumeTela TV** não aparecer, atualize a lista na TV e confira se o Wi-Fi permite comunicação entre os aparelhos.

<!-- /coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:fe47df2c0839857ff7425136e94a15b39912591396905c7a11dfd22773cf7aad -->

O modo **Original** envia o arquivo sem alterar seus bytes e requer que a TV suporte seus codecs. Gravar a legenda nos pixels exige recodificar, mesmo na resolução da fonte. O perfil **Alta qualidade** usa taxa de vídeo de 15 Mb/s e mantém a resolução quando o encoder aceita. O perfil de conversão usa o encoder H.264 do Android e produz áudio AAC estéreo quando selecionado. Se escolher **Gravar na imagem**, uma legenda de texto embutida pode exigir a leitura inicial de todo o arquivo para preservar a formatação; a conversão segue numa única sessão, sem a emenda após seis segundos. Usar uma legenda separada ou um vídeo já baixado reduz o trabalho da rede. A velocidade de conversão depende do aparelho e do vídeo. O Estúdio exige Android de 64 bits e um Wi-Fi IPv4 privado; a navegação normal do app continua disponível nas variantes de 32 bits.

**Igual à fonte** mantém os tempos dos quadros na recodificação sem forçar uma taxa inteira. Nos perfis H.264, selecione um limite de FPS se precisar reduzir o trabalho da TV. O H.264 continua compatível com 8 bits; uma fonte HDR pode ser adaptada para SDR.

**Preservar vídeo** copia a faixa H.264 ou HEVC sem recodificar (incluindo 10 bits e a sinalização HDR da faixa, quando presentes). O áudio pode ser convertido. Pelo Site local, legendas de texto embutidas podem aparecer como WebVTT. Esse modo não grava a legenda nos pixels e requer que o receptor suporte o codec original. Para Dolby Vision e preservação integral do arquivo com seus metadados, use **Original**.

<!-- /coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:40f9fc4218e7020d0ead73e289d9a234d7322a3821b5f3c4d3921b2c9424d4e9 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:930854b6017b1f81dc6805e1965afb04b777e1cdda85ca25d6350d0fc790ec58 -->

No **Site local**, **Legenda na TV** mostra a faixa de texto em WebVTT conforme o vídeo é convertido. É a opção rápida padrão para texto embutido; alguns efeitos ASS não aparecem nesse modo. **Gravar na imagem** mantém os efeitos ASS: primeiro o celular extrai somente a faixa selecionada e suas fontes para um arquivo temporário, depois grava a legenda enquanto converte o vídeo. A preparação mostra a quantidade de dados lidos da origem e o tempo decorrido. Uma legenda separada ASS, SSA, SRT ou VTT dispensa a leitura prévia do vídeo. Faixas de imagem, como PGS, são gravadas durante a conversão.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:5cb84b8bb1852049b54b25cb0f8c6c4522285f4ad56c85306edb3fe9fb02487a -->

No modo que preserva a formatação da legenda de texto embutida, o celular baixa uma cópia temporária do original. A extração da legenda e a recodificação leem a mesma cópia local; ela é apagada quando a conversão termina ou a sessão é encerrada.

Para ativar **Gravar aos poucos (experimental)**, selecione uma faixa de texto embutida. No Site local, escolha também **Gravar na imagem**. A opção grava texto simples no Site local e no DLNA, com fontes e efeitos ASS simplificados. Os leitores de vídeo e legenda compartilham os trechos recebidos da origem em um cache temporário com limite de espaço. Trechos removidos para liberar espaço podem ser requisitados novamente. Se o servidor não aceitar leitura por trechos, o app prepara a cópia local primeiro.

Em **Detalhes da conversão**, acompanhe as taxas de recebimento da nuvem, leitura e gravação local. São taxas observadas durante a sessão; variam conforme o aplicativo precisa ler ou gravar e podem ficar momentaneamente em zero. A saída de vídeo usa H.264 via MediaCodec; a decodificação, as legendas e os filtros ainda podem usar CPU. Se o MediaCodec rejeitar o formato de pixels inicial antes da transmissão, o app tenta NV12 com a mesma legenda e cadência. Fontes HDR PQ/HLG são convertidas para SDR BT.709 no perfil com recodificação; para manter o HDR original, use um perfil sem recodificação.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:7479ae892ad704ccbb094d57b1ae13b5c8b12b6ee5f8467f1f7cd94ea45c3fa7 -->

Desative **Guardar conversão para salvar depois** para manter todos os trechos temporariamente durante a sessão, sem criar arquivo final ou registro no Histórico. Isso permite voltar ao início e reconectar, mas pode precisar de espaço para a transmissão completa. Ao encerrar a sessão, os trechos são excluídos. Uma origem sem leitura por trechos ainda exige a cópia temporária antes de transmitir.

<!-- /coderabbit-ai-generated:v1 -->

No **DLNA**, o LumeTela anuncia o servidor à TV durante a preparação e renova o anúncio quando os primeiros trechos ficam prontos. Consulte a contagem de buscas respondidas no celular, atualize a lista de fontes da TV e verifique se a rede não isola dispositivos.

<!-- /coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:32193656137b18f64c02c6f2e879918fcdd315ec5f35ac7c9315360521f00cb2 -->

Use **Abrir vídeo por link** para uma URL HTTPS direta de um arquivo (por exemplo, MP4 ou MKV). Links de visualização de serviços como YouTube não são arquivos diretos. Para testar sem login, use **Testar com vídeo da nuvem**, que abre o [trailer público de Sintel](https://media.w3.org/2010/05/sintel/trailer.mp4) da Blender Foundation. Se a origem aceitar leitura por trechos, o celular lê conforme precisa. Caso contrário, ele faz uma cópia temporária, limitada pelo espaço livre e pelo teto da sessão.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:4df179614c59301c545afb1b4f7620583d81ab97abcaf4ddb3d438684e7225b1 -->

Antes de iniciar, **Resumo antes de iniciar** compara a fonte, a transmissão e o arquivo salvo. A transmissão ao vivo usa H.264 e AAC estéreo. Para o arquivo, escolha áudio AAC, AC-3, FLAC ou o mesmo formato da fonte, além do número de canais e do bitrate. Com formato, canais e bitrate da fonte selecionados, o áudio pode ser copiado sem recodificar; as combinações dependem do formato de arquivo. A taxa escolhida na recodificação é um alvo e não garante qualidade idêntica. FLAC é sem perda e não usa bitrate fixo.

Escolha **MP4**, **MKV** ou **MPEG-TS** para salvar. MP4 costuma funcionar em mais aparelhos; MKV aceita mais formatos de áudio; MPEG-TS pode ter mais sobrecarga. O bitrate e a duração determinam a maior parte do tamanho: reduzir o bitrate geralmente reduz o arquivo; FLAC e áudio com mais canais podem ocupar mais espaço. A estimativa no resumo não inclui toda a sobrecarga.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:4aba6b4e2bb94b27dd5544b888634f068fe776c840e053f8b4838d1370ba2556 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:46a97e380bcede897c227dacb20db7c995731a501e695463d6c57205caa75c73 -->

Ao aparecer **Conversão concluída**, toque em **Salvar em…** para escolher a pasta e o nome no seletor do Android, ou exclua a conversão. A aba **Histórico** mantém o resultado no celular até você decidir, mesmo após encerrar a sessão. Excluir apaga a cópia convertida e mantém o original intacto. Legendas gravadas na imagem acompanham o arquivo; o texto exibido só pelo navegador não acompanha.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:f49e2627e0148c104fafb5290b61fadfccaed780d800715050787e926e8c547a -->

Em **Estúdio de TV → Onde salvar**, selecione uma subpasta do cartão SD **antes de abrir o vídeo**. O aplicativo usa uma área própria no cartão para os trechos e o original temporário, além da pasta escolhida para o arquivo final. O Histórico mantém a localização de cada conversão pendente; reconecte o mesmo cartão para salvar ou excluir seus arquivos. As cópias temporárias não têm mais o teto de 8 GiB: o espaço livre e a reserva de segurança continuam sendo conferidos. Para montar e exportar o arquivo pode ser necessário espaço para cópias adicionais. Cartões FAT32 limitam arquivos individuais a 4 GiB.

<!-- /coderabbit-ai-generated:v1 -->

Abra **Mostrar uso do celular** durante a conversão para ver CPU e RAM do processo e o nível da bateria do aparelho. O painel é opcional e usa amostras a cada cinco segundos; não atribui o consumo total de bateria ao app nem estima uso de GPU.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

Use uma rede de confiança: outros aparelhos no mesmo Wi-Fi podem acessar a sessão enquanto ela estiver ativa. No site, **Usar MP4 pronto** e **Baixar MP4** ficam disponíveis ao terminar a conversão se você ativou a cópia.

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

O motor de transcodificação usa [FFmpegKit Video 8.1.9, LGPL](https://github.com/ffmpegkit-maintained/ffmpeg/blob/main/docs/CORRESPONDING-SOURCE.md) e a página local inclui [hls.js 1.7.4, Apache 2.0](https://github.com/video-dev/hls.js/tree/v1.7.4). A licença do hls.js acompanha os arquivos da página.

## Compilar

Requer JDK 17 e Android SDK Platform 36. Use o Gradle Wrapper do projeto:

```sh
ANIGUI_TEST_FFMPEG=/usr/bin/ffmpeg ./gradlew :androidApp:testDebugUnitTest :androidApp:lintDebug :androidApp:assemblePreview
```

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:64dfc7df1ae98ae63ce964677fa21f2f624f33b94fb9d6f3247416aa7ba27ec9 -->

O teste de mídia usa FFmpeg no computador quando `ANIGUI_TEST_FFMPEG` é definido. Os APKs de teste assinados ficam em `androidApp/build/outputs/apk/preview/`; escolha `arm64-v8a` para a maioria dos celulares.

A edição Preview atualiza o LumeTela 2.3.0 e posteriores, com o mesmo pacote `moe.twicestans.anigui.android.tv23` e a mesma chave de assinatura. Em outro ambiente, aponte `LUMETELA_UPDATE_KEYSTORE` para a cópia privada da chave original. Se o alias e as senhas da cópia forem diferentes dos padrões do keystore de teste, use `LUMETELA_UPDATE_KEY_ALIAS`, `LUMETELA_UPDATE_STORE_PASSWORD` e `LUMETELA_UPDATE_KEY_PASSWORD`. Guarde uma cópia privada da chave fora do repositório. A build Preview recusa certificados diferentes para evitar APKs que não instalem como atualização. A variante `debug` continua disponível para desenvolvimento local.

Para detalhes do Discord e da versão original, veja [a documentação do Android 1.1.0](androidApp/README.md).

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->

<!-- /coderabbit-ai-generated:v1 -->


<!-- /coderabbit-ai-generated:v1 -->
