#!/usr/bin/env python3
"""Gera dois arquivos .xmind de exemplo (formato atual e legado) em ../samples/.

Uso:  python3 tools/make_sample_xmind.py
Requer apenas a biblioteca padrão (zipfile, json, zlib/struct p/ PNGs).
"""
import json
import struct
import zipfile
import zlib
from pathlib import Path


def png_bytes(width=800, height=400, top=(21, 101, 192), bottom=(0, 137, 123)):
    """PNG RGB simples com degradê vertical (miniatura/imagem de exemplo)."""

    def chunk(tag: bytes, data: bytes) -> bytes:
        return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)

    rows = []
    for y in range(height):
        t = y / max(height - 1, 1)
        r = int(top[0] + (bottom[0] - top[0]) * t)
        g = int(top[1] + (bottom[1] - top[1]) * t)
        b = int(top[2] + (bottom[2] - top[2]) * t)
        rows.append(b"\x00" + bytes([r, g, b]) * width)
    ihdr = struct.pack(">IIBBBBB", width, height, 8, 2, 0, 0, 0)
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", ihdr) + chunk(b"IDAT", zlib.compress(b"".join(rows))) + chunk(b"IEND", b"")


def topic(tid, title, **kw):
    t = {"id": tid, "class": "topic", "title": title}
    t.update(kw)
    return t


def make_new(path: Path):
    diag = png_bytes(400, 200, top=(94, 53, 177), bottom=(0, 121, 107))
    content = [
        {
            "id": "sheet-1",
            "class": "sheet",
            "title": "Projeto",
            "rootTopic": topic(
                "root",
                "Projeto: Aplicativo Android",
                children={
                    "attached": [
                        topic(
                            "ideia",
                            "Ideia",
                            notes={"plain": {"content": "Ler arquivos .xmind exportados do desktop."}},
                            labels=["visão geral"],
                        ),
                        topic(
                            "func",
                            "Funcionalidades",
                            children={
                                "attached": [
                                    topic("login", "Login com Google", markers=[{"markerId": "task-done"}]),
                                    topic(
                                        "mapa",
                                        "Mapa de tópicos",
                                        image={"src": "resources/diagrama.png", "width": 400, "height": 200},
                                        hyperlink="https://developer.android.com",
                                        markers=[{"markerId": "priority-1"}],
                                        labels=["prioridade alta"],
                                        notes={
                                            "html": {
                                                "content": "<p>Começar pela <b>lista expansível</b> (MVP).</p>"
                                            }
                                        },
                                    ),
                                ]
                            },
                        ),
                        topic("cron", "Cronograma", labels=["planejamento"]),
                    ],
                    "detached": [topic("flut", "Lembrete flutuante")],
                    "summary": [topic("resumo", "Resumo: começar pelo MVP")],
                },
            ),
        },
        {
            "id": "sheet-2",
            "class": "sheet",
            "title": "Backlog",
            "rootTopic": topic(
                "root2",
                "Backlog",
                children={
                    "attached": [
                        topic("b1", "Renderizar mapa em Canvas"),
                        topic("b2", "Exportar para Markdown"),
                    ]
                },
            ),
        },
    ]
    meta = {"creator": {"name": "xmind-reader-android (exemplo)", "version": "1.0"}}
    with zipfile.ZipFile(path, "w", zipfile.ZIP_DEFLATED) as z:
        z.writestr("content.json", json.dumps(content, ensure_ascii=False, indent=2))
        z.writestr("meta.json", json.dumps(meta, ensure_ascii=False))
        z.writestr("Thumbnails/thumbnail.png", png_bytes())
        z.writestr("resources/diagrama.png", diag)


LEGACY_XML = """<?xml version="1.0" encoding="UTF-8" standalone="no"?>
<xmap-content xmlns="urn:xmind:xmap:xmlns:content:2.0" timestamp="1700000000000">
  <sheet id="sheet-legado" timestamp="1700000000000">
    <topic id="root-legado" structure-class="org.xmind.ui.logic.right" timestamp="1700000000000">
      <title>Mapa legado (XMind 8)</title>
      <children>
        <topics type="attached">
          <topic id="l1" timestamp="1700000000000">
            <title>Primeiro ramo</title>
            <notes><plain>Nota do formato XML antigo.</plain></notes>
            <labels><label>legado</label></labels>
            <markers><marker marker-id="task-done"/></markers>
          </topic>
          <topic id="l2" timestamp="1700000000000">
            <title>Segundo ramo com imagem</title>
            <image href="xap:attachment/diagrama.png"/>
          </topic>
        </topics>
      </children>
    </topic>
    <topic id="flut-legado" timestamp="1700000000000">
      <title>Tópico flutuante da planilha</title>
    </topic>
    <relationships/>
  </sheet>
</xmap-content>
"""


def make_legacy(path: Path):
    with zipfile.ZipFile(path, "w", zipfile.ZIP_DEFLATED) as z:
        z.writestr("content.xml", LEGACY_XML)
        z.writestr("meta.xml", '<?xml version="1.0"?><meta><Creator><Name>exemplo</Name></Creator></meta>')
        z.writestr("thumbnail.png", png_bytes(800, 400, top=(183, 28, 28), bottom=(245, 124, 0)))
        z.writestr("attachments/diagrama.png", png_bytes(400, 200, top=(46, 125, 50), bottom=(156, 39, 176)))


def main():
    out = Path(__file__).resolve().parent.parent / "samples"
    out.mkdir(parents=True, exist_ok=True)
    make_new(out / "exemplo-novo.xmind")
    make_legacy(out / "exemplo-legado.xmind")
    for f in sorted(out.glob("*.xmind")):
        print(f"gerado: {f} ({f.stat().st_size} bytes)")


if __name__ == "__main__":
    main()
