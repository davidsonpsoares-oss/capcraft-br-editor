# Como ajudar o CapCraft BR

## Sem programar

**Teste no seu celular.** Abra um [relato de teste](../../issues/new/choose) contando o modelo, a memória, a versão do Android e o que funcionou ou não. Um bom roteiro:

1. Importar um vídeo gravado no próprio celular (se possível, 4K ou HDR) e dar play.
2. Aplicar um efeito, um filtro e uma transição.
3. Gerar legendas automáticas e trocar o modelo.
4. Colocar um texto atrás da pessoa.
5. Exportar em 1080p e assistir ao resultado até o fim, conferindo som e imagem.

**Relate falhas.** Diga o que fez, o que esperava e o que aconteceu. Não envie vídeos com pessoas que não autorizaram.

## Programando

1. Monte o ambiente com o guia [Como recriar o projeto](docs/COMO-RECRIAR.md).
2. Crie uma cópia (fork), um ramo e faça uma mudança por vez.
3. Rode os testes e abra um pull request dizendo **em qual celular você testou**. Se não testou em aparelho, diga isso também.

Regras que mantêm o app confiável:

- **Primeiro funcionar em qualquer aparelho, depois ser rápido.** Um recurso que trava ou tira a voz de sincronia é pior do que não ter o recurso.
- Otimização nova precisa de um caminho antigo de reserva, que volta sozinho se ela falhar.
- Números de desempenho só entram se foram medidos, com o modelo do aparelho.
- Texto novo vai em `res/values` (inglês) e em `res/values-pt-rBR` (português). Há um teste que reprova texto sem tradução.
- Código, som, fonte ou modelo de terceiros precisa ter licença compatível com a AGPL-3.0 e entrar nos avisos.

## Onde fica cada parte

Os caminhos partem de `src/crates/`.

| Assunto | Onde |
|---|---|
| Interface (Kotlin e Compose) | `capcraft-android/android/app/src/main/java/` |
| Ligação entre Kotlin e Rust | `capcraft-android/src/` |
| Prévia, proxy e áudio | `concat-host/src/` |
| Leitura e gravação de vídeo | `concat-media/src/` |
| Desenho na GPU | `concat-render/src/` |
| Efeitos, filtros e transições | `concat-effects/packages/` |
| Exportação | `concat-export/src/` |
| Legendas e fontes | `concat-text/` |

Ao contribuir, você concorda em publicar sua mudança sob a licença AGPL-3.0-or-later.
