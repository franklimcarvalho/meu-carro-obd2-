# Checklist de conferência — Meu Carro OBD2 (Android)

## O que foi corrigido do projeto enviado

1. **Ícone ausente** — o manifesto apontava `@mipmap/ic_launcher` sem
   nenhum recurso. Agora há ícone vetorial próprio
   (`drawable/ic_launcher_foreground.xml`, velocímetro azul neon),
   adaptive icon para Android 8.0+ (`mipmap-anydpi-v26/`) e versão
   legada para Android 7 (`drawable/ic_launcher_legacy.xml`), sem binários.
2. **gradlew falso** — o script de 27 bytes (`exec gradle "$@"`) foi
   removido. O workflow usa `gradle/actions/setup-gradle@v4` com
   **Gradle 8.5** (compatível com AGP 8.2.2), JDK Temurin 17,
   `gradle assembleDebug` e `upload-artifact` do APK, com gatilhos
   `push` + `workflow_dispatch`. Nenhum wrapper foi inventado.
3. **Permissões por versão** — `BLUETOOTH_CONNECT`/`BLUETOOTH_SCAN` só
   são pedidos no Android 12+ (API 31+); no Android 11 ou anterior valem
   `BLUETOOTH`/`BLUETOOTH_ADMIN` com `maxSdkVersion=30`. Acessos a
   aparelhos pareados e nome têm `try/catch` de `SecurityException` com
   mensagem em português. Permissão de localização foi removida (o app
   só usa aparelho já pareado).
4. **Leitura ELM327** — reescrita para ler bytes até o prompt `>`, com
   prazo por comando (ATZ com prazo maior), drenagem de resposta
   atrasada, inicialização ATZ/ATE0/ATL0/ATS0/ATH0/ATSP0 + teste 0100 e
   tradução de NO DATA / ? / SEARCHING / UNABLE TO CONNECT /
   BUS INIT ERROR / CAN ERROR, com log visível e limitado.
5. **Funções que faltavam** — tensão (ATRV e PID 0142), carga do motor
   (0104), acelerador (0111), ar de admissão (010F); falhas confirmadas
   (03) e pendentes (07) com decodificação P/C/B/U e dicionário offline
   em português (60+ códigos; desconhecido sem inventar significado);
   apagar falhas (04) só com confirmação dupla; seletor quando há mais
   de um adaptador pareado (ou nenhum nome reconhecido).
6. **Abastecimento** — aceita vírgula e ponto (inclusive `1.234,56`),
   histórico salvo em JSON no aparelho, listagem, exclusão do último,
   limpar tudo com confirmação e consumo tanque cheio a tanque cheio
   (estimativa declarada quando não há dois tanques cheios).
7. **Robustez** — geração de loops para reconectar sem duplicar leitura,
   socket fechado ao desconectar, log com limite,
   interface em português, tema preto/azul neon, botões grandes.
8. **Consumo/Gasolina/Tanque** — área própria no menu em grade
   (Painel, Consumo/Tanque, Falhas DTC, Abastecimentos,
   Configurações/Ajuda; identidade própria, sem copiar o Car Scanner):
   consumo instantâneo via MAF rotulado como estimativa (indisponível
   sem MAF, sem inventar), consumo médio da sessão/viagem integrando
   distância e fluxo, litros e custo da sessão, custo por km, consumo
   do tanque pelos abastecimentos, litros restantes (nível PID 012F x
   capacidade configurável, ou valor manual) e autonomia estimada com
   a fonte de cada número. Padrões editáveis: gasolina **R$ 6,34/litro**
   e referência **14 km/l** (valores informados pelo Franklim);
   capacidade do tanque começa vazia para ele preencher.
9. **Temperatura em destaque** — primeiro item do painel, atenção a
   partir de 105 °C e crítico a partir de 115 °C, sem diagnosticar causa.

10. **Verificar falhas — motor e elétrica (v1.5)** — botão
    **VERIFICAR FALHAS** na seção Falhas/Diagnóstico e atalho no
    Painel: varredura em um toque pela conexão do serviço (trava de um
    comando por vez, sem derrubar loop/viagem), com progresso na tela.
    Lê confirmadas (03), pendentes (07) e permanentes (0A — se o
    carro/ELM não responder, diz que não foi possível ler, sem
    inventar), MIL e monitores de prontidão (0101), temperatura,
    rotação, carga, acelerador, MAF (0110)/MAP (010B), ajustes de
    combustível (0106/0107) e avanço de ignição (010E) quando o carro
    informa, com leitura normal/atenção/crítico e faixa declarada, sem
    diagnosticar causa definitiva. Parte elétrica: tensão ATRV/0142
    interpretada por estado (desligado: referência 12,4–12,8 V, atenção
    abaixo de 12,2 V, crítico abaixo de 11,8 V; ligado/carregando:
    referência 13,5–14,8 V, abaixo de 13,2 V pode não carregar, acima
    de 15 V sobrecarga), declarada como leitura indicativa e não teste
    completo, com teste orientado em duas etapas e as duas medições
    registradas no aparelho. Códigos agrupados por sistema (Motor,
    Elétrica e sensores, Emissões, Transmissão, Rede/comunicação,
    Outros) com severidade simples; desconhecido sem significado
    inventado. Resumo com data/hora, compartilhar/copiar em texto e
    apagar só com confirmação dupla. Desconectado, pede para conectar
    sem resultado fingido; NO DATA/timeout viram não informado.
11. **Velocidade precisa (v1.5)** — correção configurável somada à
    velocidade do carro, padrão **-2 km/h** (medição do Franklim: o
    app marcava 2 km/h a mais), editável em Configurações com vírgula/
    ponto e faixa sã de -15 a +15, salva e aplicada na hora no
    serviço, onde a velocidade é processada: velocímetro, distância
    da viagem, velocidade média/máxima do relatório, km/l instantâneo
    e velocidade na notificação. Nunca negativa (parado continua 0,
    sem distância fantasma). Painel mostra a conta (carro 62 → exibido
    60 km/h, correção -2). Trocar com viagem em andamento vale dali em
    diante, sem reescrever o passado.

## Validação executada aqui (sem Java/Android SDK nesta máquina)

- `python3 tests/conferencia.py` — conferência estática completa:
  XMLs bem-formados, ids do layout x `R.id` do Kotlin, referências
  `@drawable/@mipmap/@color/@string/@style`, permissões do manifesto,
  workflow YAML (gatilhos, Temurin 17, Gradle 8.5, assembleDebug,
  artefato), presença das funções/PIDs/comandos, contagem do
  dicionário DTC, balanceamento de chaves/parênteses e exemplos das
  fórmulas do parser espelhados em Python.
- Revisão manual do Kotlin: imports, tipos, null-safety, threads e
  ciclo de vida.

**Não foi compilado aqui** — não há JDK/Android SDK nesta máquina e
instalar a toolchain completa baixaria gigabytes.

## O que só o build e o carro confirmam

- [ ] GitHub Actions verde gerando `app-debug.apk` (compilação de verdade).
- [ ] Instalação do APK no celular do Franklim (fontes desconhecidas).
- [ ] Pareamento com o ELM327 dele (PIN 1234/0000) e conexão SPP.
- [ ] Resposta da central do carro ao PID 0100 e aos PIDs do painel.
- [ ] Se o carro informa nível de combustível (012F) e MAF (0110).
- [ ] Leitura real de falhas (03/07) e comportamento ao apagar (04).
- [ ] Verificação completa no carro (v1.5): permanentes (0A), MIL e
      monitores (0101), ajustes (0106/0107), avanço (010E), MAP (010B)
      e tensão desligado/ligado nas duas etapas.
- [ ] Velocidade precisa no carro (v1.5): conferir a correção de
      -2 km/h contra GPS/painel e ajustar em Configurações se preciso.
- [ ] Capacidade do tanque e modelo/ano/motor do carro para calibrar
      autonomia e conferir os números com o uso real.
- [ ] Segundo plano no aparelho dele: minimizar, apagar a tela e voltar
      sem desconectar; notificação com km/km/l/gasto; desconectar pela
      notificação gerando o relatório; permissão de notificação e
      economia de bateria do aparelho (liberar o app se preciso).
- [ ] Reconexão automática ao desligar o carro/afastar o adaptador.

10. **Interface cluster (v1.2)** — medidores circulares de velocidade e
    rotação em Canvas (GaugeView) com gradiente, ticks numerados,
    ponteiro animado e varredura inicial ao abrir/conectar; barras de
    nível animadas (LevelBarView) para temperatura, combustível, carga
    e acelerador; cards grandes e legíveis; menu em grade com ícones
    vetoriais próprios e destaque da seção aberta; ponto de status
    pulsante quando conectado/conectando. Sem modo de dados fingidos:
    desconectado, medidores zerados e demais valores em "--".
11. **Relatório final de desempenho (v1.3)** — coleta desde a conexão
    (início/fim, duração, km, litros estimados via MAF, km/l médio,
    gasto e custo por km com o preço do litro usado, velocidade média
    e máxima, rotação máxima, temperatura máxima, tensão mínima/máxima
    e combustível inicial/final quando informado; indisponível sem
    inventar). Botão RELATÓRIO FINAL no Painel, em Consumo/Tanque e na
    tela do relatório (6ª opção do menu em grade, ícone próprio), com
    confirmação ao finalizar conectado e geração automática ao
    desconectar com viagem válida (mais de 0,1 km ou 1 minuto
    conectado); sem viagem, mensagem honesta. Cards de destaque KM
    PERCORRIDOS / KM POR LITRO / GASTO ESTIMADO, comparação com a
    referência configurada (padrão 14 km/l) e gasto na referência.
    Histórico dos últimos 50 relatórios salvo no aparelho
    (SharedPreferences/JSON), abrir pelo histórico, excluir com
    confirmação, compartilhar por Intent de texto e copiar.
12. **Segundo plano sem desconectar (v1.4)** — conexão ELM327, loop de
    leitura e estatísticas da viagem saíram da MainActivity para o
    `ObdService` (foreground service, tipo `connectedDevice` no
    Android 14+ com `FOREGROUND_SERVICE_CONNECTED_DEVICE`): minimizar,
    trocar de app, apagar a tela, destruir a tela ou tirar o app dos
    recentes não desconecta nem zera a contagem; ao reabrir, a tela se
    liga ao estado atual do serviço (ouvintes fracos, um loop só).
    Notificação permanente com canal próprio mostrando km percorridos,
    km/l médio e gasto estimado, toque abre o app e ação Desconectar
    encerra gerando o relatório final. `POST_NOTIFICATIONS` pedida em
    tempo de uso no Android 13+ sem travar a conexão se negar (com
    aviso de que o Android pode matar o serviço). WakeLock parcial só
    enquanto conectado, liberado ao desconectar. Reconexão automática
    até 5 tentativas com espera crescente sem zerar a viagem;
    desconexão manual nunca reconecta; sem volta, relatório final salvo
    e aviso na notificação. Sessão gravada no aparelho para retomar se
    o processo for morto. Desconectado, serviço para e notificação
    some. Tela Consumo explica o "--" (desconectado, sem MAF, parado
    com l/h da marcha lenta, sem nível ou sem capacidade do tanque) e
    Configurações traz ajuda de segundo plano/bateria com botão para
    as configurações do app.
