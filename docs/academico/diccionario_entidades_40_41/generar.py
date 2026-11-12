"""Genera el diccionario de las entidades 40 y 41 (DOCX + XLSX + ZIP) con la biblioteca estandar.
El DOCX reutiliza styles.xml, numbering.xml y el tema del documento academico (ruta en el 2.o argumento) para que los estilos
Ttulo5 (3.5.1.1.x) y Descripcin (Tabla N) sean los mismos; las estructuras XML replican la Tabla 82."""
import json, re, sys, zipfile, hashlib
from pathlib import Path
from xml.sax.saxutils import escape

BASE = Path(__file__).parent
OUT = Path(sys.argv[1])
ACAD = zipfile.ZipFile(sys.argv[2])  # documento academico .docx, solo lectura
def leer(n): return ACAD.read(n).decode('utf-8')
OUT.mkdir(parents=True, exist_ok=True)
C = json.loads((BASE / 'contenido.json').read_text(encoding='utf-8'))['entidades']
ESPERADO = {'credenciales_fuente': 12, 'agentes_wazuh': 19}
for e in C:
    assert len(e['atributos']) == ESPERADO[e['nombre']], (e['nombre'], len(e['atributos']))
    assert len({a[0] for a in e['atributos']}) == len(e['atributos'])

ARIAL = '<w:rFonts w:ascii="Arial" w:hAnsi="Arial" w:cs="Arial"/>'
def rpr(sz=24, b=False): return f'<w:rPr>{ARIAL}{"<w:b/>" if b else ""}<w:sz w:val="{sz}"/><w:szCs w:val="{sz}"/></w:rPr>'
def run(t, sz=24, b=False): return f'<w:r>{rpr(sz, b)}<w:t xml:space="preserve">{escape(t)}</w:t></w:r>'

def p_cuerpo(t):  # igual que la descripcion de la Entidad 39
    return (f'<w:p><w:pPr><w:spacing w:line="360" w:lineRule="auto"/><w:ind w:left="1008"/><w:jc w:val="both"/>{rpr()}</w:pPr>'
            f'{run(t)}</w:p>')

def p_titulo(e):
    return f'<w:p><w:pPr><w:pStyle w:val="Ttulo5"/></w:pPr><w:r><w:t xml:space="preserve">Entidad {e["numero"]}. {escape(e["titulo"])}</w:t></w:r></w:p>'

def p_leyenda(e):
    b = '<w:rPr><w:b/><w:bCs/></w:rPr>'
    sw = '\\r 83 ' if e['tabla'] == 83 else ''  # fija 83 tras la Tabla 82 aunque Word recalcule; la 84 continua sola
    return (f'<w:p><w:pPr><w:pStyle w:val="Descripcin"/><w:keepNext/><w:jc w:val="center"/></w:pPr>'
            f'<w:r>{b}<w:t xml:space="preserve">Tabla </w:t></w:r><w:r>{b}<w:fldChar w:fldCharType="begin"/></w:r>'
            f'<w:r>{b}<w:instrText xml:space="preserve"> SEQ Tabla {sw}\\* ARABIC </w:instrText></w:r><w:r>{b}<w:fldChar w:fldCharType="separate"/></w:r>'
            f'<w:r><w:rPr><w:b/><w:bCs/><w:noProof/></w:rPr><w:t>{e["tabla"]}</w:t></w:r><w:r>{b}<w:fldChar w:fldCharType="end"/></w:r>'
            f'<w:r><w:t xml:space="preserve"> {e["nombre"]}</w:t></w:r></w:p>')

ANCHOS = (2098, 2008, 2835)
def celda(t, ancho, centro, encabezado=False):
    va = '' if encabezado else '<w:vAlign w:val="center"/>'
    sp = '<w:spacing w:line="360" w:lineRule="auto"/>' if encabezado else '<w:spacing w:after="0" w:line="360" w:lineRule="auto"/>'
    jc = '<w:jc w:val="center"/>' if centro else ''
    return (f'<w:tc><w:tcPr><w:tcW w:w="{ancho}" w:type="dxa"/><w:shd w:val="clear" w:color="auto" w:fill="auto"/>{va}</w:tcPr>'
            f'<w:p><w:pPr>{sp}{jc}{rpr()}</w:pPr>{run(t, b=encabezado)}</w:p></w:tc>')

def tabla(e):
    borde = 'w:val="single" w:sz="4" w:space="0" w:color="auto"'
    x = ('<w:tbl><w:tblPr><w:tblW w:w="0" w:type="auto"/><w:jc w:val="center"/><w:tblBorders>'
         + ''.join(f'<w:{k} {borde}/>' for k in ('top', 'left', 'bottom', 'right', 'insideH', 'insideV'))
         + '</w:tblBorders><w:tblLayout w:type="fixed"/><w:tblLook w:val="04A0" w:firstRow="1" w:lastRow="0" w:firstColumn="1" w:lastColumn="0" w:noHBand="0" w:noVBand="1"/></w:tblPr>'
         + '<w:tblGrid>' + ''.join(f'<w:gridCol w:w="{a}"/>' for a in ANCHOS) + '</w:tblGrid>')
    x += ('<w:tr><w:trPr><w:cantSplit/><w:tblHeader/><w:jc w:val="center"/></w:trPr>'
          + celda('Atributo', ANCHOS[0], True, True) + celda('Tipo de dato', ANCHOS[1], True, True) + celda('Descripción y uso', ANCHOS[2], True, True) + '</w:tr>')
    for nom, tipo, desc in e['atributos']:
        x += ('<w:tr><w:trPr><w:cantSplit/><w:jc w:val="center"/></w:trPr>'
              + celda(nom, ANCHOS[0], True) + celda(tipo, ANCHOS[1], True) + celda(desc, ANCHOS[2], False) + '</w:tr>')
    return x + '</w:tbl>'

def p_fk(e):  # Arial 9 centrado, una referencia por linea (como la Tabla 82)
    partes = []
    for i, f in enumerate(e['fk']):
        if i: partes.append(f'<w:r>{rpr(18)}<w:br/></w:r>')
        partes.append(run(('Referencias FK declaradas: ' if i == 0 else '') + f, 18))
    return (f'<w:p><w:pPr><w:spacing w:line="360" w:lineRule="auto"/><w:ind w:left="1008"/><w:jc w:val="center"/>{rpr(18)}</w:pPr>'
            + ''.join(partes) + '</w:p>')

doc_xml = leer('word/document.xml')
raiz = doc_xml[doc_xml.find('<w:document'):doc_xml.find('<w:body>')]
cuerpo = ''
for e in C:
    cuerpo += p_titulo(e) + p_cuerpo(e['descripcion']) + p_cuerpo(e['relaciones']) + p_leyenda(e) + tabla(e) + p_fk(e) + p_cuerpo(e['controles'])
sect = ('<w:sectPr><w:pgSz w:w="11906" w:h="16838"/><w:pgMar w:top="1418" w:right="1418" w:bottom="1418" w:left="1701" '
        'w:header="720" w:footer="720" w:gutter="0"/><w:cols w:space="720"/></w:sectPr>')
documento = '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>\n' + raiz + '<w:body>' + cuerpo + sect + '</w:body></w:document>'

# Numeracion: en ESTE archivo independiente la lista de Titulo 5 (numId 4) arranca en 3.5.1.1.40; al pegar en el documento
# academico manda la numeracion del destino (mismo estilo), que continua tras la Entidad 39.
numeracion = leer('word/numbering.xml')
m = re.search(r'<w:num w:numId="4"[^>]*>\s*<w:abstractNumId w:val="\d+"/>', numeracion)
assert m, 'no se encontro numId 4'
# Word ignora startOverride en niveles superiores no usados: se redefine solo el nivel 4 con el prefijo literal 3.5.1.1.
over = ('<w:lvlOverride w:ilvl="4"><w:startOverride w:val="40"/><w:lvl w:ilvl="4"><w:start w:val="40"/><w:numFmt w:val="decimal"/>'
        '<w:pStyle w:val="Ttulo5"/><w:lvlText w:val="3.5.1.1.%5"/><w:lvlJc w:val="left"/><w:pPr><w:ind w:left="1008" w:hanging="1008"/></w:pPr></w:lvl></w:lvlOverride>')
numeracion = numeracion[:m.end()] + over + numeracion[m.end():]

estilos = leer('word/styles.xml')
tema = leer('word/theme/theme1.xml')
fuentes = ('<?xml version="1.0" encoding="UTF-8" standalone="yes"?>\n<w:fonts xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">'
           '<w:font w:name="Arial"><w:panose1 w:val="020B0604020202020204"/><w:charset w:val="00"/><w:family w:val="swiss"/><w:pitch w:val="variable"/></w:font>'
           '<w:font w:name="Times New Roman"><w:panose1 w:val="02020603050405020304"/><w:charset w:val="00"/><w:family w:val="roman"/><w:pitch w:val="variable"/></w:font>'
           '<w:font w:name="Calibri"><w:panose1 w:val="020F0502020204030204"/><w:charset w:val="00"/><w:family w:val="swiss"/><w:pitch w:val="variable"/></w:font></w:fonts>')
ajustes = ('<?xml version="1.0" encoding="UTF-8" standalone="yes"?>\n<w:settings xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">'
           '<w:defaultTabStop w:val="708"/><w:characterSpacingControl w:val="doNotCompress"/><w:compat>'
           '<w:compatSetting w:name="compatibilityMode" w:uri="http://schemas.microsoft.com/office/word" w:val="15"/></w:compat></w:settings>')
W = 'application/vnd.openxmlformats-officedocument.wordprocessingml.'
tipos = ('<?xml version="1.0" encoding="UTF-8" standalone="yes"?>\n<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">'
         '<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/>'
         f'<Override PartName="/word/document.xml" ContentType="{W}document.main+xml"/><Override PartName="/word/styles.xml" ContentType="{W}styles+xml"/>'
         f'<Override PartName="/word/numbering.xml" ContentType="{W}numbering+xml"/><Override PartName="/word/settings.xml" ContentType="{W}settings+xml"/>'
         f'<Override PartName="/word/fontTable.xml" ContentType="{W}fontTable+xml"/>'
         '<Override PartName="/word/theme/theme1.xml" ContentType="application/vnd.openxmlformats-officedocument.theme+xml"/>'
         '<Override PartName="/docProps/core.xml" ContentType="application/vnd.openxmlformats-package.core-properties+xml"/></Types>')
R = 'http://schemas.openxmlformats.org/officeDocument/2006/relationships/'
rels_raiz = ('<?xml version="1.0" encoding="UTF-8" standalone="yes"?>\n<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">'
             f'<Relationship Id="rId1" Type="{R}officeDocument" Target="word/document.xml"/>'
             '<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties" Target="docProps/core.xml"/></Relationships>')
rels_doc = ('<?xml version="1.0" encoding="UTF-8" standalone="yes"?>\n<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">'
            f'<Relationship Id="rId1" Type="{R}styles" Target="styles.xml"/><Relationship Id="rId2" Type="{R}numbering" Target="numbering.xml"/>'
            f'<Relationship Id="rId3" Type="{R}settings" Target="settings.xml"/><Relationship Id="rId4" Type="{R}fontTable" Target="fontTable.xml"/>'
            f'<Relationship Id="rId5" Type="{R}theme" Target="theme/theme1.xml"/></Relationships>')
core = ('<?xml version="1.0" encoding="UTF-8" standalone="yes"?>\n<cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties" '
        'xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:dcterms="http://purl.org/dc/terms/" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">'
        '<dc:title>IncideSec - Diccionario de datos, entidades 40 y 41</dc:title><dc:creator>Brian Zapana</dc:creator>'
        '<dcterms:created xsi:type="dcterms:W3CDTF">2026-11-11T00:00:00Z</dcterms:created></cp:coreProperties>')

ruta_docx = OUT / 'IncideSec_Diccionario_Entidades_40_41.docx'
with zipfile.ZipFile(ruta_docx, 'w', zipfile.ZIP_DEFLATED) as z:
    for n, t in (('[Content_Types].xml', tipos), ('_rels/.rels', rels_raiz), ('word/_rels/document.xml.rels', rels_doc), ('word/document.xml', documento),
                 ('word/styles.xml', estilos), ('word/numbering.xml', numeracion), ('word/settings.xml', ajustes), ('word/fontTable.xml', fuentes),
                 ('word/theme/theme1.xml', tema), ('docProps/core.xml', core)):
        z.writestr(n, t)

# ---------------- XLSX: una hoja por entidad (Arial 12, bordes negros, encabezado centrado y en negrita) ----------------
def col(i): return 'ABC'[i]
def hoja(e):
    filas = [(f'Tabla {e["tabla"]} {e["nombre"]}', None, None), ('Atributo', 'Tipo de dato', 'Descripción y uso')] + [tuple(a) for a in e['atributos']]
    filas += [(None, None, None), ('Referencias FK declaradas: ' + ' '.join(e['fk']), None, None), (e['descripcion'], None, None),
              (e['relaciones'], None, None), (e['controles'], None, None)]
    xml = []
    for r, fila in enumerate(filas, start=1):
        celdas = []
        for c, v in enumerate(fila):
            if v is None: continue
            if r == 1: s = 3
            elif r == 2: s = 1
            elif r <= len(e['atributos']) + 2: s = 4 if c < 2 else 2
            else: s = 5
            celdas.append(f'<c r="{col(c)}{r}" t="inlineStr" s="{s}"><is><t xml:space="preserve">{escape(v)}</t></is></c>')
        alto = ''
        if r > len(e['atributos']) + 3 and fila[0]:  # filas combinadas A:C: Excel no ajusta su altura solo
            alto = f' ht="{max(1, -(-len(fila[0]) // 100)) * 16}" customHeight="1"'
        elif 2 < r <= len(e['atributos']) + 2:
            alto = f' ht="{max(1, -(-len(fila[2]) // 70)) * 16}" customHeight="1"'
        xml.append(f'<row r="{r}"{alto}>' + ''.join(celdas) + '</row>')
    n = len(e['atributos']) + 2
    fus = ''.join(f'<mergeCell ref="A{r}:C{r}"/>' for r in [1] + list(range(n + 2, n + 7)))
    return ('<?xml version="1.0" encoding="UTF-8" standalone="yes"?>\n<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" '
            'xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheetPr><pageSetUpPr fitToPage="1"/></sheetPr><sheetViews><sheetView workbookViewId="0">'
            '<pane ySplit="2" topLeftCell="A3" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews>'
            '<cols><col min="1" max="1" width="26" customWidth="1"/><col min="2" max="2" width="18" customWidth="1"/><col min="3" max="3" width="80" customWidth="1"/></cols>'
            '<sheetData>' + ''.join(xml) + f'</sheetData><mergeCells count="{1 + 5}">{fus}</mergeCells>'
            '<pageMargins left="0.5" right="0.5" top="0.75" bottom="0.75" header="0.3" footer="0.3"/>'
            '<pageSetup paperSize="9" orientation="landscape" fitToWidth="1" fitToHeight="0"/></worksheet>')

estilos_x = ('<?xml version="1.0" encoding="UTF-8" standalone="yes"?>\n<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">'
             '<fonts count="2"><font><sz val="12"/><name val="Arial"/></font><font><b/><sz val="12"/><name val="Arial"/></font></fonts>'
             '<fills count="2"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill></fills>'
             '<borders count="2"><border><left/><right/><top/><bottom/><diagonal/></border>'
             '<border><left style="thin"><color rgb="FF000000"/></left><right style="thin"><color rgb="FF000000"/></right>'
             '<top style="thin"><color rgb="FF000000"/></top><bottom style="thin"><color rgb="FF000000"/></bottom><diagonal/></border></borders>'
             '<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>'
             '<cellXfs count="6"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>'
             '<xf numFmtId="0" fontId="1" fillId="0" borderId="1" xfId="0" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>'
             '<xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1" applyAlignment="1"><alignment vertical="center" wrapText="1"/></xf>'
             '<xf numFmtId="0" fontId="1" fillId="0" borderId="0" xfId="0" applyFont="1" applyAlignment="1"><alignment horizontal="center"/></xf>'
             '<xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>'
             '<xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0" applyAlignment="1"><alignment vertical="top" wrapText="1"/></xf>'
             '</cellXfs><cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles></styleSheet>')
nombres = [f'Tabla {e["tabla"]} {e["nombre"]}'[:31] for e in C]
libro = ('<?xml version="1.0" encoding="UTF-8" standalone="yes"?>\n<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" '
         'xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets>'
         + ''.join(f'<sheet name="{escape(n)}" sheetId="{i + 1}" r:id="rId{i + 1}"/>' for i, n in enumerate(nombres)) + '</sheets></workbook>')
S = 'application/vnd.openxmlformats-officedocument.spreadsheetml.'
tipos_x = ('<?xml version="1.0" encoding="UTF-8" standalone="yes"?>\n<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">'
           '<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/>'
           f'<Override PartName="/xl/workbook.xml" ContentType="{S}sheet.main+xml"/><Override PartName="/xl/styles.xml" ContentType="{S}styles+xml"/>'
           + ''.join(f'<Override PartName="/xl/worksheets/sheet{i + 1}.xml" ContentType="{S}worksheet+xml"/>' for i in range(len(C))) + '</Types>')
rels_libro = ('<?xml version="1.0" encoding="UTF-8" standalone="yes"?>\n<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">'
              + ''.join(f'<Relationship Id="rId{i + 1}" Type="{R}worksheet" Target="worksheets/sheet{i + 1}.xml"/>' for i in range(len(C)))
              + f'<Relationship Id="rId{len(C) + 1}" Type="{R}styles" Target="styles.xml"/></Relationships>')
ruta_xlsx = OUT / 'IncideSec_Diccionario_Entidades_40_41.xlsx'
with zipfile.ZipFile(ruta_xlsx, 'w', zipfile.ZIP_DEFLATED) as z:
    z.writestr('[Content_Types].xml', tipos_x)
    z.writestr('_rels/.rels', rels_raiz.replace('word/document.xml', 'xl/workbook.xml').replace('<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties" Target="docProps/core.xml"/>', ''))
    z.writestr('xl/workbook.xml', libro); z.writestr('xl/_rels/workbook.xml.rels', rels_libro); z.writestr('xl/styles.xml', estilos_x)
    for i, e in enumerate(C): z.writestr(f'xl/worksheets/sheet{i + 1}.xml', hoja(e))

ruta_zip = OUT / 'IncideSec_Diccionario_Entidades_40_41.zip'
with zipfile.ZipFile(ruta_zip, 'w', zipfile.ZIP_DEFLATED) as z:
    for p in (ruta_docx, ruta_xlsx): z.write(p, p.name)
for p in (ruta_docx, ruta_xlsx, ruta_zip):
    print(p.name, p.stat().st_size, hashlib.sha256(p.read_bytes()).hexdigest())
print({e['nombre']: len(e['atributos']) for e in C})
