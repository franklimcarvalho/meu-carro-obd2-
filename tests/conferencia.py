#!/usr/bin/env python3
"""
Conferência estática do projeto Meu Carro OBD2.

Roda sem Java/Android SDK: valida XML, referências de recursos, manifesto,
workflow do GitHub Actions, presença das funções pedidas e exemplos das
fórmulas do ObdParser espelhadas em Python (a conta é a mesma; isto NÃO
executa o Kotlin nem prova que o APK compila — quem prova é o Actions).

Uso: python3 tests/conferencia.py   (a partir da raiz do projeto)
Sai com código 0 se tudo passar, 1 se algo falhar.
"""

import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

RAIZ = Path(__file__).resolve().parent.parent
ANDROID_NS = "{http://schemas.android.com/apk/res/android}"

falhas = []
total = 0


def conferir(condicao, descricao):
    global total
    total += 1
    if condicao:
        print(f"  OK    {descricao}")
    else:
        print(f"  FALHA {descricao}")
        falhas.append(descricao)


def ler(relativo):
    return (RAIZ / relativo).read_text(encoding="utf-8")


print("== Arquivos e estrutura ==")
arquivos_esperados = [
    "README.md",
    "build.gradle",
    "settings.gradle",
    "gradle.properties",
    "app/build.gradle",
    "app/proguard-rules.pro",
    "app/src/main/AndroidManifest.xml",
    "app/src/main/res/layout/activity_main.xml",
    "app/src/main/res/values/strings.xml",
    "app/src/main/res/values/colors.xml",
    "app/src/main/res/values/themes.xml",
    "app/src/main/res/drawable/ic_launcher_foreground.xml",
    "app/src/main/res/drawable/bg_fundo.xml",
    "app/src/main/res/drawable/bg_cluster.xml",
    "app/src/main/res/drawable/bg_card_destaque.xml",
    "app/src/main/res/drawable/bg_menu.xml",
    "app/src/main/res/drawable/bg_menu_ativo.xml",
    "app/src/main/res/drawable/bg_dot_ok.xml",
    "app/src/main/res/drawable/bg_dot_aviso.xml",
    "app/src/main/res/drawable/bg_dot_erro.xml",
    "app/src/main/res/drawable/ic_painel.xml",
    "app/src/main/res/drawable/ic_consumo.xml",
    "app/src/main/res/drawable/ic_falhas.xml",
    "app/src/main/res/drawable/ic_abastecimento.xml",
    "app/src/main/res/drawable/ic_config.xml",
    "app/src/main/res/drawable/ic_relatorio.xml",
    "app/src/main/res/drawable/ic_launcher_legacy.xml",
    "app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml",
    "app/src/main/res/mipmap-anydpi-v26/ic_launcher_round.xml",
    ".github/workflows/build-apk.yml",
    "docs/CHECKLIST.md",
]
for relativo in arquivos_esperados:
    conferir((RAIZ / relativo).is_file(), f"existe {relativo}")

kotlin_dir = RAIZ / "app/src/main/java/com/meucarro/obd2"
arquivos_kotlin = sorted(kotlin_dir.glob("*.kt"))
conferir(
    [a.name for a in arquivos_kotlin]
    == [
        "ConfigStore.kt",
        "Diagnostico.kt",
        "DtcDictionary.kt",
        "Elm327Client.kt",
        "FuelStore.kt",
        "GaugeView.kt",
        "LevelBarView.kt",
        "MainActivity.kt",
        "ObdParser.kt",
        "ObdService.kt",
        "TripReportStore.kt",
    ],
    "arquivos Kotlin esperados presentes",
)
conferir(not (RAIZ / "gradlew").exists(), "gradlew falso removido (sem wrapper inventado)")

print("== XML bem-formado ==")
xmls = sorted((RAIZ / "app/src/main").rglob("*.xml"))
for caminho in xmls:
    try:
        ET.parse(caminho)
        conferir(True, f"XML válido: {caminho.relative_to(RAIZ)}")
    except ET.ParseError as erro:
        conferir(False, f"XML inválido: {caminho.relative_to(RAIZ)} ({erro})")

print("== Referências de recursos ==")
layout = ET.parse(RAIZ / "app/src/main/res/layout/activity_main.xml")
ids_layout = {
    elem.get(ANDROID_NS + "id").replace("@+id/", "")
    for elem in layout.iter()
    if elem.get(ANDROID_NS + "id")
}
conferir(len(ids_layout) >= 50, f"layout tem {len(ids_layout)} ids únicos")

codigo_kotlin = "\n".join(a.read_text(encoding="utf-8") for a in arquivos_kotlin)
ids_usados = set(re.findall(r"R\.id\.(\w+)", codigo_kotlin))
conferir(
    ids_usados <= ids_layout,
    f"todos os R.id do Kotlin existem no layout (faltando: {sorted(ids_usados - ids_layout)})",
)
conferir("R.layout.activity_main" in codigo_kotlin, "MainActivity usa R.layout.activity_main")

recursos = {
    "drawable": {p.stem for p in (RAIZ / "app/src/main/res/drawable").glob("*.xml")},
    "mipmap": {
        p.stem
        for pasta in (RAIZ / "app/src/main/res").glob("mipmap*")
        for p in pasta.glob("*.xml")
    },
}
valores = {}
for nome in ("strings", "colors", "themes"):
    arvore = ET.parse(RAIZ / f"app/src/main/res/values/{nome}.xml")
    for elem in arvore.getroot():
        valores.setdefault(elem.tag, set()).add(elem.get("name"))
recursos["string"] = valores.get("string", set())
recursos["color"] = valores.get("color", set())
recursos["style"] = valores.get("style", set())

todos_xml = "\n".join(p.read_text(encoding="utf-8") for p in xmls)
for tipo in ("drawable", "mipmap", "color", "string", "style"):
    citados = set(re.findall(rf"@{tipo}/([\w.]+)", todos_xml))
    faltando = {c for c in citados if c not in recursos[tipo]}
    conferir(not faltando, f"referências @{tipo}/ resolvem (faltando: {sorted(faltando)})")

print("== Manifesto e permissões ==")
manifesto = ET.parse(RAIZ / "app/src/main/AndroidManifest.xml").getroot()
permissoes = {
    elem.get(ANDROID_NS + "name"): elem.get(ANDROID_NS + "maxSdkVersion")
    for elem in manifesto.findall("uses-permission")
}
conferir(
    permissoes.get("android.permission.BLUETOOTH") == "30"
    and permissoes.get("android.permission.BLUETOOTH_ADMIN") == "30",
    "BLUETOOTH/BLUETOOTH_ADMIN limitadas ao Android 11 ou anterior (maxSdk 30)",
)
conferir(
    "android.permission.BLUETOOTH_CONNECT" in permissoes
    and "android.permission.BLUETOOTH_SCAN" in permissoes,
    "BLUETOOTH_CONNECT e BLUETOOTH_SCAN declaradas para Android 12+",
)
conferir(
    "android.permission.ACCESS_FINE_LOCATION" not in permissoes,
    "sem permissão de localização (app só usa aparelho já pareado)",
)
aplicacao = manifesto.find("application")
conferir(
    aplicacao is not None
    and aplicacao.get(ANDROID_NS + "icon") == "@drawable/ic_launcher_legacy"
    and aplicacao.get(ANDROID_NS + "roundIcon") == "@mipmap/ic_launcher_round",
    "ícone do manifesto aponta para recursos que existem",
)
atividades = manifesto.findall(".//activity")
conferir(
    len(atividades) == 1 and atividades[0].get(ANDROID_NS + "exported") == "true",
    "MainActivity única e exportada (launcher)",
)

for permissao in (
    "android.permission.POST_NOTIFICATIONS",
    "android.permission.FOREGROUND_SERVICE",
    "android.permission.FOREGROUND_SERVICE_CONNECTED_DEVICE",
    "android.permission.WAKE_LOCK",
):
    conferir(permissao in permissoes, f"permissão de segundo plano: {permissao}")
servicos = manifesto.findall(".//service")
conferir(
    len(servicos) == 1
    and servicos[0].get(ANDROID_NS + "name") == ".ObdService"
    and servicos[0].get(ANDROID_NS + "exported") == "false"
    and servicos[0].get(ANDROID_NS + "foregroundServiceType") == "connectedDevice",
    "ObdService no manifesto: não exportado, tipo connectedDevice",
)
main_activity = ler("app/src/main/java/com/meucarro/obd2/MainActivity.kt")
trecho_on_destroy = main_activity.split("override fun onDestroy()")[1].split("private fun")[0]
conferir(
    "fechar()" not in trecho_on_destroy
    and "desconectar" not in trecho_on_destroy.lower().replace("não desconecta", ""),
    "onDestroy da tela NÃO desconecta (conexão vive no serviço)",
)
conferir(
    "Elm327Client" not in main_activity.split("class MainActivity")[1].split("override fun onCreate")[0]
    or "cliente =" not in main_activity,
    "tela não segura o cliente ELM327 (quem segura é o serviço)",
)

print("== Workflow do GitHub Actions ==")
try:
    import yaml

    workflow = yaml.safe_load(ler(".github/workflows/build-apk.yml"))
    # YAML 1.1 lê a chave "on" como booleano True.
    gatilhos = workflow.get(True, workflow.get("on", {}))
    conferir(
        isinstance(gatilhos, dict) and "push" in gatilhos and "workflow_dispatch" in gatilhos,
        "workflow dispara em push e manualmente (workflow_dispatch)",
    )
    passos = workflow["jobs"]["build"]["steps"]
    usos = [p.get("uses", "") for p in passos]
    comandos = [p.get("run", "") for p in passos]
    conferir(any(u.startswith("actions/checkout@") for u in usos), "passo checkout presente")
    conferir(any(u.startswith("actions/setup-java@") for u in usos), "passo setup-java presente")
    java = next(p for p in passos if p.get("uses", "").startswith("actions/setup-java@"))
    conferir(
        java["with"]["distribution"] == "temurin" and str(java["with"]["java-version"]) == "17",
        "JDK Temurin 17",
    )
    gradle = next(p for p in passos if p.get("uses", "").startswith("gradle/actions/setup-gradle@"))
    conferir(
        str(gradle["with"]["gradle-version"]) == "8.5",
        "Gradle 8.5 via gradle/actions/setup-gradle (compatível com AGP 8.2.2)",
    )
    conferir(
        any("gradle assembleDebug" in c for c in comandos),
        "compila com 'gradle assembleDebug' (sem depender de wrapper)",
    )
    conferir(
        any(u.startswith("actions/upload-artifact@") for u in usos),
        "publica o APK como artefato",
    )
    conferir(
        "gradle-build-action" not in ler(".github/workflows/build-apk.yml"),
        "sem a action antiga gradle/gradle-build-action",
    )
except ImportError:
    conferir(False, "PyYAML disponível para validar o workflow")

print("== Gradle do projeto ==")
build_app = ler("app/build.gradle")
conferir("namespace 'com.meucarro.obd2'" in build_app, "namespace com.meucarro.obd2")
conferir("minSdk 24" in build_app and "targetSdk 34" in build_app, "minSdk 24 / targetSdk 34")
conferir("versionCode 6" in build_app, "versionCode incrementado para 6")
conferir('versionName "1.5"' in build_app, "versionName 1.5")
conferir("viewBinding" not in build_app, "sem viewBinding não usado")
conferir("material" not in build_app, "sem dependência Material não usada")
conferir(
    "8.2.2" in ler("build.gradle") and "1.9.22" in ler("build.gradle"),
    "AGP 8.2.2 e Kotlin 1.9.22 mantidos",
)

print("== Funções pedidas presentes no código ==")
exigencias = {
    "UUID SPP do Bluetooth clássico": "00001101-0000-1000-8000-00805F9B34FB",
    "leitura até o prompt do ELM327": "lerAtePrompt",
    "inicialização ATZ": '"ATZ"',
    "eco desligado ATE0": '"ATE0"',
    "protocolo automático ATSP0": '"ATSP0"',
    "tratamento NO DATA": "NO DATA",
    "tratamento UNABLE TO CONNECT": "UNABLE TO CONNECT",
    "tratamento BUS INIT": "BUS INIT",
    "permissão só Android 12+": "Build.VERSION_CODES.S",
    "SecurityException tratado": "SecurityException",
    "seletor de dispositivo pareado": "mostrarSeletorDispositivo",
    "tensão ATRV": '"ATRV"',
    "tensão PID 0142": '"0142"',
    "carga do motor 0104": '"0104"',
    "acelerador 0111": '"0111"',
    "ar de admissão 010F": '"010F"',
    "combustível 012F": '"012F"',
    "MAF 0110": '"0110"',
    "falhas confirmadas modo 03": 'ObdService.enviarComando(comando, PRAZO_FALHAS_MS)',
    "apagar falhas modo 04": 'ObdService.enviarComando("04"',
    "confirmação dupla para apagar": "Tem certeza mesmo?",
    "medidor circular GaugeView": "class GaugeView",
    "varredura inicial dos ponteiros": "varreduraInicial",
    "medidor de velocidade": "gaugeVelocidade",
    "medidor de rotação": "gaugeRotacao",
    "faixa vermelha da rotação": "faixaVermelhaInicio",
    "medidor zerado aguardando conexão": "mostrarZeroQuandoSemValor",
    "barra de nível LevelBarView": "class LevelBarView",
    "barra de temperatura": "barTemp",
    "barra de combustível": "barComb",
    "ponto de status": "dotStatus",
    "pulso do status": "atualizarPulsoStatus",
    "menu com seção ativa destacada": "bg_menu_ativo",
    "autonomia também no painel": "txtAutonomiaPainel",
    "histórico de abastecimentos": "historico_json",
    "vírgula decimal aceita": "parseDecimal",
    "consumo da sessão integrado": "registrarAmostraSessao",
    "autonomia estimada": "litrosRestantesEstimados",
    "custo por km": "Custo por km",
    "padrão gasolina R$ 6,34": "6.34",
    "padrão referência 14 km/l": "14.0",
    "alerta temperatura atenção 105": ">= 105",
    "alerta temperatura crítico 115": ">= 115",
    "menu Consumo/Tanque": "menuConsumo",
    "menu Relatório (6a opção)": "menuRelatorio",
    "seção do relatório": "secRelatorio",
    "botão relatório final no painel": "btnRelatorioFinalPainel",
    "botão relatório final em consumo": "btnRelatorioFinalConsumo",
    "coleta de estatísticas da sessão": "registrarEstatisticasSessao",
    "sessão válida para relatório": "sessaoValidaParaRelatorio",
    "montagem do relatório atual": "montarRelatorioAtual",
    "finalizar viagem com confirmação": "finalizarViagemComConfirmacao",
    "relatório automático ao desconectar": "Relatório final salvo ao desconectar",
    "sem viagem registrada (mensagem honesta)": "Ainda não há viagem registrada",
    "histórico de relatórios salvo": "relatorios_viagem",
    "limite de 50 relatórios": "LIMITE_RELATORIOS = 50",
    "excluir relatório com confirmação": "confirmarExcluirRelatorio",
    "compartilhar relatório por Intent": "Intent.ACTION_SEND",
    "copiar relatório": "ClipData.newPlainText",
    "comparação com a referência": "textoComparacaoReferencia",
    "contas do relatório (TripMath)": "object TripMath",
    "km/l do relatório": "fun kmPorLitro",
    "gasto do relatório": "fun gastoReais",
    "velocidade média do relatório": "fun velocidadeMediaKmh",
    "combustível inicial/final da sessão": "combustivelInicialSessaoPercent",
    "temperatura máxima da sessão": "temperaturaMaximaSessaoC",
    "log com limite de tamanho": "LIMITE_LOG_CARACTERES",
    "serviço em segundo plano (foreground)": "class ObdService : Service()",
    "startForeground com tipo connectedDevice": "FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE",
    "tipo só no Android 14+": "Build.VERSION_CODES.UPSIDE_DOWN_CAKE",
    "canal de notificação próprio": "NotificationChannel",
    "notificação permanente com km/km-l/gasto": "Meu Carro OBD2 conectado",
    "ação Desconectar na notificação": 'addAction(R.drawable.ic_painel, "Desconectar"',
    "permissão de notificação Android 13+": "POST_NOTIFICATIONS",
    "negar notificação não trava a conexão": "NÃO trava a conexão",
    "WakeLock parcial enquanto conectado": "PARTIAL_WAKE_LOCK",
    "WakeLock liberado ao desconectar": "liberarWakeLock()",
    "reconexão automática com limite": "MAX_TENTATIVAS_RECONEXAO = 5",
    "espera crescente na reconexão": "ESPERAS_RECONEXAO_MS",
    "status reconectando": "StatusObd.RECONECTANDO",
    "desconexão manual nunca reconecta": "Desconexão manual: nunca reconecta",
    "sessão gravada para retomar": "sessao_obd_segundo_plano",
    "retomar sessão ao reabrir": "retomarSessaoSeNecessario",
    "ouvintes fracos (sem vazar a tela)": "WeakReference<Ouvinte>",
    "remover da tela não desconecta": "onTaskRemoved",
    "motivo do -- na tela de consumo": "txtMotivoConsumo",
    "parado mostra l/h da marcha lenta": "litrosPorHoraEstimados",
    "sem MAF explicado": "não informou o fluxo de ar (MAF)",
    "sem capacidade do tanque explicado": "falta a capacidade do tanque",
    "ajuda de bateria/segundo plano": "btnAbrirConfiguracoesApp",
    "botão verificar falhas": "btnVerificarFalhas",
    "atalho verificar falhas no painel": "btnVerificarFalhasPainel",
    "menu Falhas / Diagnóstico": "menuFalhas",
    "varredura de falhas em um toque": "executarVerificacaoFalhas",
    "progresso da verificação": "lendo falhas do motor",
    "falhas permanentes modo 0A": '"0A"',
    "permanentes sem resposta declarado": "não foi possível ler",
    "MIL e monitores PID 0101": '"0101"',
    "parser de monitores": "fun estadoMonitores",
    "ajuste combustível curto 0106": '"0106"',
    "ajuste combustível longo 0107": '"0107"',
    "avanço de ignição 010E": '"010E"',
    "MAP 010B": '"010B"',
    "agrupamento por sistema": "sistemaDoCodigo",
    "sistema elétrica e sensores": "ELETRICA_SENSORES",
    "sistema emissões": "EMISSOES",
    "sistema transmissão": "TRANSMISSAO",
    "sistema rede/comunicação": "SistemaFalha.REDE",
    "severidade simples": "severidadeDoCodigo",
    "avaliação de tensão por estado": "fun avaliarTensao",
    "faixa bateria em repouso": "12,4 a 12,8 V",
    "faixa carregamento": "13,5 a 14,8 V",
    "abaixo de 13,2 pode não carregar": "abaixo de 13,2",
    "sobrecarga acima de 15 V": "acima de 15 V",
    "teste elétrico em duas etapas": "Teste em duas etapas",
    "medições elétricas registradas": "diagnostico_eletrica",
    "leitura elétrica indicativa declarada": "não teste",
    "resumo do diagnóstico": "txtDiagnosticoResumo",
    "card motor do diagnóstico": "txtDiagnosticoMotor",
    "card elétrica do diagnóstico": "txtDiagnosticoEletrica",
    "compartilhar diagnóstico": "compartilharDiagnostico",
    "copiar diagnóstico": "copiarDiagnostico",
    "correção de velocidade padrão -2": "correcaoVelocidadeKmh: Double = -2.0",
    "correção editável em configurações": "edtCfgCorrecaoVelocidade",
    "correção aceita sinal": "numberSigned",
    "faixa sã da correção": "correcaoValida",
    "correção aplicada no serviço": "corrigirVelocidadeKmh",
    "distância com velocidade corrigida": "corrigirVelocidadePrecisaKmh",
    "velocidade do carro publicada": "velocidadeCarroKmh",
    "conta da correção no painel": "txtCorrecaoVelocidade",
    "correção vale dali em diante": "sem reescrever o já contado",
    "limpeza no onDestroy": "override fun onDestroy",
}
layout_texto = ler("app/src/main/res/layout/activity_main.xml")
for descricao, trecho in exigencias.items():
    conferir(
        trecho in codigo_kotlin or trecho in layout_texto,
        descricao,
    )

print("== Sem modo de dados fingidos ==")
# "demorando" (P0128) é palavra legítima e não pode reprovar: por isso
# os padrões miram demonstração/simulado/botões antigos, não "demo" solto
# dentro de outra palavra.
padroes_proibidos = [
    r"demonstra",
    r"simulad",
    r"btnDemo",
    r"txtDemoBanner",
    r"ic_demo",
    r"bg_banner_demo",
    r"\bdemo\b",
]
fontes_sem_fingimento = {
    "código Kotlin": codigo_kotlin,
    "layout": ler("app/src/main/res/layout/activity_main.xml"),
    "README": ler("README.md"),
    "CHECKLIST": ler("docs/CHECKLIST.md"),
}
for nome_fonte, texto_fonte in fontes_sem_fingimento.items():
    achados = [
        padrao
        for padrao in padroes_proibidos
        if re.search(padrao, texto_fonte, flags=re.IGNORECASE)
    ]
    conferir(not achados, f"sem referência a demonstração em {nome_fonte} (achados: {achados})")
conferir(
    not (RAIZ / "app/src/main/res/drawable/ic_demo.xml").exists()
    and not (RAIZ / "app/src/main/res/drawable/bg_banner_demo.xml").exists(),
    "arquivos da demonstração removidos (ícone e banner)",
)

dicionario = ler("app/src/main/java/com/meucarro/obd2/DtcDictionary.kt")
codigos = re.findall(r'"([PCBU]\d[0-9A-F]{3})"\s+to', dicionario)
conferir(len(codigos) >= 40, f"dicionário DTC com {len(codigos)} códigos (>= 40)")
conferir(len(codigos) == len(set(codigos)), "dicionário DTC sem código repetido")

print("== Sintaxe Kotlin (conferência grosseira) ==")
for caminho in arquivos_kotlin:
    texto = caminho.read_text(encoding="utf-8")
    # Remove strings e comentários para não contar chave dentro de texto.
    sem_strings = re.sub(r'"(?:\\.|[^"\\])*"', '""', texto)
    sem_comentarios = re.sub(r"//.*", "", sem_strings)
    sem_comentarios = re.sub(r"/\*.*?\*/", "", sem_comentarios, flags=re.S)
    conferir(
        sem_comentarios.count("{") == sem_comentarios.count("}"),
        f"chaves balanceadas em {caminho.name}",
    )
    conferir(
        sem_comentarios.count("(") == sem_comentarios.count(")"),
        f"parênteses balanceados em {caminho.name}",
    )
    conferir("package com.meucarro.obd2" in texto, f"package correto em {caminho.name}")

print("== Fórmulas do ObdParser (exemplos espelhados) ==")
# Mesmas contas do ObdParser.kt, com respostas ELM327 conhecidas.
conferir((0x1A * 256 + 0xF8) // 4 == 1726, "RPM: 410C1AF8 -> 1726 RPM")
conferir(0x3C == 60, "velocidade: 410D3C -> 60 km/h")
conferir(0x7B - 40 == 83, "temperatura motor: 41057B -> 83 °C")
conferir(0x46 - 40 == 30, "temperatura do ar: 410F46 -> 30 °C")
conferir(0x80 * 100 // 255 == 50, "carga/acelerador/combustível: 0x80 -> 50 %")
conferir(abs((0x05 * 256 + 0xDC) / 100.0 - 15.0) < 1e-9, "MAF: 411005DC -> 15,00 g/s")
conferir(
    abs((0x35 * 256 + 0xE8) / 1000.0 - 13.8) < 1e-9,
    "tensão do módulo: 414235E8 -> 13,8 V",
)
maf, velocidade = 15.0, 60
litros_hora = maf / 14.7 / 745.0 * 3600.0
conferir(abs(velocidade / litros_hora - 12.1) < 0.1, "consumo estimado: MAF 15 g/s a 60 km/h -> ~12,1 km/l")
# Decodificação DTC: par 01 33 -> P0133; 03 00 -> P0300; C0 35 -> C0035; U0 100 -> U0100
def dtc(a, b):
    letra = "PCBU"[(a >> 6) & 0x03]
    return f"{letra}{(a >> 4) & 0x03}{a & 0x0F:X}{(b >> 4) & 0x0F:X}{b & 0x0F:X}"

conferir(dtc(0x01, 0x33) == "P0133", "DTC: 01 33 -> P0133")
conferir(dtc(0x03, 0x00) == "P0300", "DTC: 03 00 -> P0300")
conferir(dtc(0x40, 0x35) == "C0035", "DTC: 40 35 -> C0035")
conferir(dtc(0xC1, 0x00) == "U0100", "DTC: C1 00 -> U0100")
# Consumo tanque cheio a tanque cheio: 420 km com 30 l = 14 km/l
conferir(abs(420 / 30 - 14.0) < 1e-9, "consumo do tanque: 420 km / 30 l = 14 km/l")
# Autonomia: 20 l x 14 km/l = 280 km; custo por km: 6,34 / 14 = R$ 0,45
conferir(20 * 14 == 280, "autonomia: 20 l x 14 km/l = 280 km")
conferir(abs(6.34 / 14 - 0.45) < 0.01, "custo por km: R$ 6,34 / 14 km/l = ~R$ 0,45/km")
# Relatório final: 84 km com 6 l = 14 km/l; gasto 6 x 6,34 = R$ 38,04;
# custo por km 38,04 / 84 = R$ 0,45; velocidade média 84 km em 1,5 h = 56 km/h
conferir(abs(84 / 6 - 14.0) < 1e-9, "relatório km/l: 84 km / 6 l = 14 km/l")
conferir(abs(6 * 6.34 - 38.04) < 1e-9, "relatório gasto: 6 l x R$ 6,34 = R$ 38,04")
conferir(abs(38.04 / 84 - 0.45) < 0.01, "relatório custo/km: R$ 38,04 / 84 km = ~R$ 0,45/km")
conferir(abs(84 / 1.5 - 56.0) < 1e-9, "relatório velocidade média: 84 km / 1,5 h = 56 km/h")
# Comparação: 70 km a 10 km/l gasta 7 l = R$ 44,38; na referência de
# 14 km/l seriam 5 l = R$ 31,70 (R$ 12,68 a menos)
conferir(abs(70 / 7 - 10.0) < 1e-9, "relatório abaixo da referência: 70 km / 7 l = 10 km/l")
conferir(abs(70 / 14 * 6.34 - 31.70) < 1e-9, "gasto na referência: 70 km / 14 km/l x R$ 6,34 = R$ 31,70")
conferir(abs(7 * 6.34 - 70 / 14 * 6.34 - 12.68) < 1e-9, "diferença para a referência: R$ 12,68")
# Sem MAF (litros desconhecidos) não há km/l nem gasto: conta devolve null
conferir(
    "val litros = litrosEstimados ?: return null" in codigo_kotlin,
    "sem litros estimados, km/l e gasto ficam indisponíveis (null)",
)

# Velocidade precisa: carro 62 com correção -2 -> exibido 60;
# parado (0) com correção -2 continua 0; correção +3 em 60 -> 63
def corrigir(velocidade_carro, correcao):
    return max(0, round(velocidade_carro + correcao))

conferir(corrigir(62, -2) == 60, "velocidade precisa: carro 62, correção -2 -> 60 km/h")
conferir(corrigir(0, -2) == 0, "velocidade precisa: parado continua 0 (sem negativa)")
conferir(corrigir(1, -2) == 0, "velocidade precisa: 1 - 2 não vira negativa nem fantasma")
conferir(corrigir(60, 3) == 63, "velocidade precisa: correção positiva editável soma")
conferir(
    "correcaoVelocidadeKmh: Double = -2.0" in codigo_kotlin,
    "correção padrão -2 km/h (medição do Franklim)",
)
# Agrupamento de DTC por sistema (mesmas regras do Diagnostico.kt)
def sistema(codigo):
    eletrica = {"P0030","P0036","P0101","P0102","P0106","P0110","P0113",
                "P0115","P0117","P0118","P0120","P0121","P0130","P0131",
                "P0133","P0135","P0141","P0191","P0201","P0202","P0203",
                "P0204","P0230","P0325","P0335","P0340","P0460","P0500",
                "P0562","P0563"}
    motor = {"P0128","P0171","P0172","P0174","P0175","P0505","P0507"}
    if codigo in eletrica:
        return "Elétrica e sensores"
    if codigo in motor:
        return "Motor"
    numero = int(codigo[1:], 16)
    if codigo[0] == "U":
        return "Rede/comunicação"
    if codigo[0] in "CB":
        return "Outros"
    if 0x0700 <= numero <= 0x0799:
        return "Transmissão"
    if 0x0400 <= numero <= 0x0499:
        return "Emissões"
    if 0x0600 <= numero <= 0x0699:
        return "Rede/comunicação"
    if 0x0500 <= numero <= 0x0599:
        return "Elétrica e sensores"
    if 0x0100 <= numero <= 0x0299:
        return "Elétrica e sensores"
    return "Motor"

conferir(sistema("P0300") == "Motor", "agrupamento: P0300 ignição -> Motor")
conferir(sistema("P0171") == "Motor", "agrupamento: P0171 mistura -> Motor")
conferir(sistema("P0562") == "Elétrica e sensores", "agrupamento: P0562 tensão -> Elétrica")
conferir(sistema("P0133") == "Elétrica e sensores", "agrupamento: P0133 sonda -> Elétrica/sensores")
conferir(sistema("P0420") == "Emissões", "agrupamento: P0420 catalisador -> Emissões")
conferir(sistema("P0700") == "Transmissão", "agrupamento: P0700 -> Transmissão")
conferir(sistema("U0100") == "Rede/comunicação", "agrupamento: U0100 -> Rede/comunicação")
conferir(sistema("C0035") == "Outros", "agrupamento: C0035 chassi -> Outros")
# Tensão por estado (mesmas faixas do Diagnostico.kt)
def nivel_tensao(v, ligado):
    if v is None or v <= 0:
        return "indeterminado"
    if ligado:
        if v > 15.0: return "crítico"
        if v >= 13.5: return "normal"
        if v >= 13.2: return "atenção"
        return "crítico"
    if v >= 12.4: return "normal"
    if v >= 11.8: return "atenção"
    return "crítico"

conferir(nivel_tensao(12.6, False) == "normal", "tensão desligado 12,6 V -> normal")
conferir(nivel_tensao(12.0, False) == "atenção", "tensão desligado 12,0 V -> atenção")
conferir(nivel_tensao(11.5, False) == "crítico", "tensão desligado 11,5 V -> crítico")
conferir(nivel_tensao(14.2, True) == "normal", "tensão ligado 14,2 V -> normal (carregando)")
conferir(nivel_tensao(13.3, True) == "atenção", "tensão ligado 13,3 V -> atenção")
conferir(nivel_tensao(12.8, True) == "crítico", "tensão ligado 12,8 V -> crítico (não carrega)")
conferir(nivel_tensao(15.4, True) == "crítico", "tensão ligado 15,4 V -> crítico (sobrecarga)")
conferir(nivel_tensao(None, True) == "indeterminado", "sem tensão -> indeterminado, sem inventar")
# PID 0101: A=0x83 -> MIL acesa, 3 falhas; B/C/D monitores
conferir((0x83 >> 7) & 1 == 1 and 0x83 & 0x7F == 3, "0101: A=83 -> MIL acesa, 3 falhas")
conferir((0x02 >> 7) & 1 == 0 and 0x02 & 0x7F == 2, "0101: A=02 -> MIL apagada, 2 falhas")
# Ajuste de combustível: A=128 -> 0 %; A=160 -> +25 %; avanço: A=128 -> 0 grau
conferir(abs((128 - 128) * 100 / 128) < 1e-9, "ajuste combustível: A=128 -> 0 %")
conferir(abs((160 - 128) * 100 / 128 - 25.0) < 1e-9, "ajuste combustível: A=160 -> +25 %")
conferir(abs(128 / 2 - 64) < 1e-9, "avanço de ignição: A=128 -> 0 grau")
conferir(0x64 == 100, "MAP: 410B64 -> 100 kPa")
# Modo 0A usa marcador 4A no parser
conferir('"4A"' in codigo_kotlin, "falhas permanentes: marcador 4A do modo 0A")

print()
if falhas:
    print(f"RESULTADO: {total - len(falhas)}/{total} conferências OK; {len(falhas)} falha(s):")
    for falha in falhas:
        print(f" - {falha}")
    sys.exit(1)
print(f"RESULTADO: {total}/{total} conferências OK.")
print("Lembrete: isto é conferência estática. Compilação só o GitHub Actions prova;")
print("leitura real só o teste no carro com o adaptador dele confirma.")
