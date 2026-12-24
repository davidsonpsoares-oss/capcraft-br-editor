# Ícones das ferramentas do CapCraft BR

Desenho original deste projeto, sob a mesma licença do repositório. Nada aqui foi copiado de outro
aplicativo nem de biblioteca de ícones (os de `../icons` são Lucide e os de `../icons-material`,
Material Symbols).

- **Nome do arquivo:** o id da ferramenta em `Dock.kt` (`split.svg` é a de `Tool("split", ...)`).
  Os de `home_` são da tela inicial.
- **Grade:** 24 x 24, com o desenho entre 2 e 22, já contando a espessura do traço.
- **Linha:** traço de 1,75 com pontas e cantos redondos, sem preenchimento.
- **Tom:** formas com `data-layer="tone"`, preenchidas, atrás da linha. O app pinta essa camada com a
  cor da área (`Area`, em `Theme.kt`). O tom marca o que a ferramenta mexe ou produz: o pedaço
  cortado, a pessoa, a onda. Furo em uma forma se faz com o contorno interno no sentido contrário.
- **Formas aceitas:** `path`, `circle`, `ellipse`, `rect`, `line`, `polyline` e `polygon`, sem
  `transform`, sem grupos com estilo e sem espessura própria.
- **Conferir a 26 px**, o tamanho da barra: se duas partes se juntam ali, falta espaço.

`CapIconsTask`, em `android/app/build.gradle.kts`, gera `CapIcons.of(id)` a partir desta pasta.
`CapIconsTest` cobra um arquivo por ferramenta e só aceita desenhos iguais que estejam na lista dele.
