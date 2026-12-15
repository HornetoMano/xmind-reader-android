# Leitor XMind para Android (esqueleto)

App Android em Kotlin + Jetpack Compose que abre arquivos `.xmind`, faz o
parse dos dois formatos existentes e mostra a árvore de tópicos em uma
lista hierárquica expansível (com busca, notas, rótulos, marcadores,
hyperlinks, imagens incorporadas e miniatura do arquivo).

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
                              Lista expansível + detalhe do tópico
```

## Formatos suportados

| Formato | Origem | Arquivo-chave no ZIP |
|---|---|---|
| Atual | XMind Zen / 2020+ | `content.json` |
| Legado | XMind ≤ 8 | `content.xml` (+ `attachments/`) |

## Estrutura

```text
app/src/main/java/br/felipe/xmindreader/
├── MainActivity.kt                  Activity (Compose) + intent VIEW p/ .xmind
├── model/XmindModel.kt              XmindDocument / MindMapSheet / XmindTopic
├── parser/
│   ├── XmindParser.kt               Deszipa com limites de segurança e despacha
│   ├── JsonTopicParser.kt           Parser de content.json (org.json)
│   └── XmlTopicParser.kt            Parser de content.xml (XmlPullParser)
└── ui/
    ├── XmindTreeScreen.kt           Tela: botão SAF, exemplo, busca, lista expansível
    └── TopicDetailDialog.kt         Detalhe: notas, imagem, link, marcadores

tools/make_sample_xmind.py           Gera samples/exemplo-novo.xmind e exemplo-legado.xmind
app/src/main/assets/samples/         Cópia do exemplo-novo.xmind (botão "Abrir exemplo")
samples/                             Arquivos gerados para testar manualmente
app/src/test/.../XmindParserTest.kt  Testes (Robolectric) dos dois formatos
```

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

- Renderização é **outline** (lista), não o mapa visual com curvas — esse é
  o próximo passo natural (Canvas customizado ou WebView+JS).
- Relações (setas), callouts, estilo do tema/fontes e posicionamento são
  ignorados; apenas a hierarquia de tópicos é lida.
- Tópicos de resumo e flutuantes são exibidos marcados ("resumo" /
  "flutuante") ao final do nível, não na posição visual original.

## Próximos passos sugeridos

1. Desenhar o mapa clássico em Compose `Canvas` (distribuição balanceada
   esquerda/direita a partir do tópico central).
2. Exportar a árvore para Markdown/JSON para compartilhar.
3. Editar tópicos e salvar de volta como `.xmind` (reescrever o ZIP).
