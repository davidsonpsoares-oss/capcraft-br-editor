<p align="center"><img src="docs/images/capcraft-512.png" alt="Ícone do CapCraft BR" width="120"></p>

<h1 align="center">CapCraft BR</h1>

<p align="center">
  <b>Editor de vídeo para Android, gratuito, de código aberto e em português do Brasil.</b><br>
  Legendas animadas, texto atrás da pessoa, filtros, efeitos e transições. Sem anúncios, sem conta e sem marca d'água.
</p>

<p align="center">
  <a href="../../releases/latest"><b>Baixar o APK</b></a> ·
  <a href="#o-que-ele-faz">O que ele faz</a> ·
  <a href="#em-quais-celulares-funciona">Celulares</a> ·
  <a href="CONTRIBUTING.md">Ajudar o projeto</a> ·
  <a href="docs/COMO-RECRIAR.md">Compilar do zero</a> ·
  <a href="#in-english">English</a>
</p>

<p align="center">
  <img src="docs/images/editor.png" alt="Tela de edição com a prévia, a linha do tempo e faixas coloridas para cada efeito" width="240">
  <img src="docs/images/efeitos.png" alt="Painel de efeitos com miniaturas" width="240">
  <img src="docs/images/inicio.png" alt="Tela inicial do aplicativo" width="240">
</p>

## O que é

O CapCraft BR edita vídeos direto no celular. O vídeo não é enviado para nenhum servidor: corte, legenda, efeito e exportação acontecem no aparelho. A internet só é usada para baixar, uma vez, os modelos de recursos como legendas automáticas e recorte de pessoa.

É uma versão brasileira modificada do [CapCraft for Android](https://github.com/artcraft-android/capcraft-android), com foco em vídeo 4K e HDR, legendas em português e uma interface organizada por área.

## O que ele faz

- **Edição:** cortar, dividir, juntar, velocidade e curvas, congelar, inverter, sobreposição, máscara, chroma key e quadros-chave.
- **Legendas:** automáticas em português, no próprio aparelho, com modelos animados palavra por palavra (karaokê) e intensidade ajustável em quatro níveis.
- **Texto atrás da pessoa** e remoção de fundo.
- **Filtros, efeitos, efeitos corporais e transições**, com miniatura e faixa colorida na linha do tempo mostrando onde cada um começa e termina.
- **Som:** efeitos sonoros, dublagem, volume, redução de ruído e isolamento de voz.
- **4K e HDR:** edição com cópias leves dos vídeos pesados e conversão das cores HDR.
- **Exportação** de 480p a 4K, 24 a 60 quadros por segundo, em vídeo, GIF ou foto.

## Instalar

1. No celular, abra a página de [versões](../../releases/latest) e baixe o arquivo `.apk`.
2. Toque no arquivo e permita a instalação por esse navegador, se o Android pedir.
3. Para conferir se o arquivo está íntegro, compare o código SHA-256 publicado junto da versão.

É preciso Android 10 ou mais novo e processador de 64 bits (arm64). O aplicativo não está na Play Store.

## Em quais celulares funciona

| Aparelho | Situação |
|---|---|
| Galaxy S23 Ultra | Testado: edição, efeitos e exportação de vídeo de quase 7 minutos |
| Galaxy S25 FE | Ainda não testado |
| Aparelhos com 3 ou 4 GB de memória | Ainda não testado; o app reduz o trabalho sozinho nesses casos |

**Testou em outro celular?** [Conte o resultado](../../issues/new/choose), mesmo que tenha dado tudo certo. É a ajuda que o projeto mais precisa.

## Como ajudar

Não é preciso programar: testar, relatar falhas e corrigir textos já ajuda muito. Veja o [guia de contribuição](CONTRIBUTING.md).

## Compilar

O passo a passo completo, partindo de um computador limpo, está em [Como recriar o projeto](docs/COMO-RECRIAR.md).

## Créditos e licença

O projeto existe graças a:

- [CapCraft for Android](https://github.com/artcraft-android/capcraft-android), da ArtCraft Team e colaboradores: o aplicativo original.
- [Concat](https://github.com/jub0t/concat), de Jareer Abdullah e colaboradores: o motor de edição.
- [CapCraft Forge](https://github.com/android-forge/capcraft-forge): 27 efeitos e transições e algumas correções.
- FFmpeg, whisper.cpp, ONNX Runtime, sherpa-onnx e os demais listados em [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) e no [aviso do aplicativo](src/crates/capcraft-android/NOTICE.md).

Licença [AGPL-3.0-or-later](LICENSE): você pode usar, estudar, modificar e distribuir. Se distribuir uma versão modificada, precisa manter os créditos e publicar o código dela sob a mesma licença.

CapCraft BR não tem vínculo com a ByteDance nem com o CapCut, e não é feito nem endossado pelos projetos acima.

## In English

CapCraft BR is a free, open-source video editor for Android, built for Brazilian Portuguese speakers: on-device automatic captions with animated word-by-word styles, text behind people, filters, effects, transitions, and 4K/HDR editing. No ads, no account, no watermark. It is a modified build of [CapCraft for Android](https://github.com/artcraft-android/capcraft-android), licensed under AGPL-3.0-or-later. Download the APK from [Releases](../../releases/latest); reports from other phones are very welcome.
