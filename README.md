# Leitor XMind para Android (esqueleto)

App Android em Kotlin + Jetpack Compose que abre arquivos `.xmind`, faz o
parse dos dois formatos existentes e mostra a árvore de tópicos em dois
modos alternáveis: **Lista** (hierarquia expansível, com busca, notas,
rótulos, marcadores, hyperlinks, imagens incorporadas e miniatura) e
**Mapa** (mapa mental visual desenhado em Canvas, com pan/zoom por gestos
e por botões, toque num nó para ver os detalhes). Inclui tema
claro/escuro/sistema persistido e verificação de atualizações nas
Releases do GitHub.

```text
arquivo.xmind (ZIP)
   │
   ├─ content.json ──► JsonTopicParser ─┐
   ├─ content.xml  ──► XmlTopicParser ──┤
   │                                    ▼
   │                            XmindDocument (modelo único)
   │                                    │
   ├─ resources/ ou attachments/ ──► imagens dos tópicos
   └─ Thumbnails/thumbnail.png ───► prévia do mapa
                                        │
                                        ▼
                              Lista expansível ou Mapa (Canvas) + detalhe do tópico
```

## Formatos suportados

| Formato | Origem | Arquivo-chave no ZIP |
|---|---|---|
| Atual | XMind Zen / 2020+ | `content.json` |
| Legado | XMind ≤ 8 | `content.xml` (+ `attachments/`) |

## Estrutura

```text
app/src/main/java/br/felipe/xmindreader/
├── MainActivity.kt                  Activity (Compose) + tema claro/escuro/sistema
├── model/XmindModel.kt              XmindDocument / MindMapSheet / XmindTopic
├── parser/
│   ├── XmindParser.kt               Deszipa com limites de segurança e despacha
│   ├── JsonTopicParser.kt           Parser de content.json (org.json)
│   └── XmlTopicParser.kt            Parser de content.xml (XmlPullParser)
├── prefs/AppPreferences.kt          Tema, modo Lista/Mapa e controle do auto-check
├── update/UpdateChecker.kt          Releases do GitHub: parse + comparação de versões
└── ui/
    ├── XmindTreeScreen.kt           Tela: SAF, exemplo, busca, alternância Lista/Mapa
    ├── TopicDetailDialog.kt         Detalhe: notas, imagem, link, marcadores
    ├── ThemeDialog.kt               Seletor de tema (sistema/claro/escuro)
    ├── UpdateDialog.kt              Resultado da verificação de atualizações
    └── mindmap/
        ├── MindMapLayout.kt         Layout puro do mapa (ramificações L/D balanceadas)
        └── MindMapView.kt           Canvas navegável: pan, zoom, toque no nó

tools/make_sample_xmind.py           Gera samples/exemplo-novo.xmind e exemplo-legado.xmind
app/src/main/assets/samples/         Cópia do exemplo-novo.xmind (botão "Abrir exemplo")
samples/                             Arquivos gerados para testar manualmente
app/src/test/.../                        Testes: parser, layout do mapa e UpdateChecker
```

## Recursos

- **Tema escuro:** botão *Tema* na tela inicial — Sistema (segue o aparelho),
  Claro ou Escuro; a escolha fica salva (SharedPreferences) e vale para
  toda a UI, inclusive o Mapa.
- **Modo Mapa:** alternância *Lista/Mapa* acima da árvore. Ao entrar, o mapa
  ocupa a tela cheia (sem TopAppBar, sem controles e com as barras do
  sistema ocultas; o botão *← Lista* ou o Back do sistema volta). Arraste
  para mover, pinçe (ou use `+`/`−`) para zoom, `⌂` para enquadrar tudo e
  toque num nó para abrir os detalhes. Os nós são dimensionados pelo texto
  real medido, então títulos longos quebram em várias linhas sem corte. O
  último modo usado é lembrado.
- **Atualizações:** botão *Verificar atualizações* consulta a última
  Release de `HornetoMano/xmind-reader-android` no GitHub e compara com a
  versão instalada (`BuildConfig.VERSION_NAME`). Se houver versão nova,
  oferece o download direto do APK da Release. Na abertura, a checagem
  automática roda no máximo 1×/dia (somente-leitura, sem login) e só
  interrompe se existir atualização. Requer a permissão `INTERNET`.

## Como abrir e rodar

### Android Studio

1. Abra a pasta `xmind-reader-android/` no Android Studio.
2. Deixe o Gradle sincronizar (ele baixa o wrapper 8.9 na primeira vez).
3. Rode no emulador/dispositivo (SDK mínimo 26, alvo 34).

Na tela inicial use **Abrir .xmind** (seletor de arquivos do sistema, sem
permissões) ou **Abrir exemplo** para testar na hora. O app também aparece
em "Abrir com" ao tocar em um `.xmind` no gerenciador de arquivos.

### Linha de comando

Requer JDK 17 e o Android SDK (API 34). Com o SDK em `/opt/android-sdk`:

```bash
export ANDROID_HOME=/opt/android-sdk
./gradlew assembleDebug        # gera o APK em app/build/outputs/apk/debug/
./gradlew testDebugUnitTest    # testes do parser
python3 tools/make_sample_xmind.py   # (re)gera os .xmind de exemplo
```

## Limitações deste esqueleto (de propósito)

- No modo Mapa, os nós não são reposicionados conforme o arquivo: o layout
  é recalculado (ramificações balanceadas L/D). A largura dos nós é medida
  do texto real (máx. ~260dp, com quebra de linhas), então títulos muito
  longos geram nós altos/largos em vez de texto cortado.
- Relações (setas), callouts, estilo do tema/fontes e posicionamento
  originais são ignorados; apenas a hierarquia de tópicos é lida.
- No modo Lista, tópicos de resumo e flutuantes são exibidos marcados
  ("resumo" / "flutuante"); no Mapa ficam à direita da raiz com cor própria.
- O verificador de atualizações baixa o APK pelo navegador (navegador/anexo
  da Release); ainda não há download/instalação dentro do app nem
  verificação de assinatura.

## Próximos passos sugeridos

1. Minimapa e "centralizar no tópico buscado" no modo Mapa.
2. Exportar a árvore para Markdown/JSON para compartilhar.
3. Editar tópicos e salvar de volta como `.xmind` (reescrever o ZIP).
