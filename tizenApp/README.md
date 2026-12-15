<!-- coderabbit-ai-generated:v1 -->

# LumeTela TV para Samsung S90C

Projeto Tizen Web para a TV Samsung, com interface em português e controle remoto. Esta edição se conecta ao Estúdio no celular. A TV pode abrir o Acervo, Downloads e Stremio pelo Estúdio e receber o vídeo original ou convertido.

## Experimentar sem instalar

1. Atualize o **LumeTela do celular para 3.29.1**.
2. No celular, abra **Mais → Estúdio de TV → Ativar site da TV**.
3. Na TV, abra o navegador e digite o endereço exibido seguido de **/samsung**. Exemplo: **http://192.168.1.3:8766/samsung**.
4. Use **OK** para pausar ou retomar, **←/→** para voltar ou avançar 10 segundos e **Voltar** para sair da tela cheia. O avanço depende de quanto do vídeo já está disponível.

## Instalar como app Tizen

Este ZIP contém o projeto, ainda sem assinatura. Para instalar, use um computador na mesma rede:

1. Instale o [Tizen Studio e as extensões de TV e de certificados Samsung](https://developer.samsung.com/smarttv/develop/getting-started/setting-up-sdk/installing-tv-sdk.html).
2. Na TV, abra **Apps → Configurações**, digite **12345**, ligue o modo desenvolvedor e informe o **IP do computador**. Reinicie a TV. Siga o [guia da Samsung para conectar a TV ao SDK](https://developer.samsung.com/smarttv/develop/getting-started/using-sdk/tv-device.html).
3. No **Device Manager**, adicione a TV pelo IP. No **Certificate Manager**, crie um [perfil de certificado Samsung para TV](https://developer.samsung.com/smarttv/develop/getting-started/setting-up-sdk/creating-certificates.html), incluindo o **DUID** da TV no certificado de distribuição.
4. Importe o projeto Tizen Web ou crie um projeto **TV Web Application** e copie os arquivos `config.xml`, `index.html`, `launcher.css`, `launcher.js` e `icon.png` para a raiz dele. Execute **Run As → Tizen Web Application** com a TV conectada. O SDK gera e instala o **WGT assinado**.
5. Ao abrir o app, informe o **IP do celular**, desta vez, igual ao endereço mostrado pelo Estúdio (porta **8766**).

## Alcance desta edição

A TV usa o Estúdio ativo no celular. Os modos independente e híbrido do app Android TV ainda não foram portados. O fluxo da interface e a reprodução de uma amostra compatível foram checados no Chromium; a instalação e os codecs na S90C ainda precisam ser verificados no aparelho.
