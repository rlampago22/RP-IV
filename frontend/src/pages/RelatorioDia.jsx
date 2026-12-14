import { useCallback, useEffect, useState } from 'react'
import { buscarResumoDia, instanteDoDiaLocal } from '../api/historico.js'
import { CODIGO_POR_ID, CODIGO_POR_TIPO } from '../data/sensores.js'
import { nomeReator } from '../data/reatores.js'
import { authApi } from '../services/authApi.js'
import TabelaLivroTurno, { resumoDoLivro } from '../components/TabelaLivroTurno.jsx'

/**
 * "Relatório do dia" (issue #115): o resumo do que o sistema registrou no dia + o livro de turno.
 *
 * Blocos, de cima para baixo:
 *  1. Quem operou — linha do tempo de turnos; trecho sem operador aparece como "sem operador logado".
 *  2. Resumo operacional — mín/média/máx dos 4 parâmetros e tempo em cada status.
 *  3. Ocorrências de alarme — cada trecho fora do estável, com início, fim e sensores; e falhas.
 *  4. Emergências — as que estiveram abertas no dia (o backend não guarda reator na emergência,
 *     então aparecem em qualquer reator).
 *  5. Livro de turno — registros escritos pelos operadores, com contagem por tipo.
 *
 * Os blocos 1–3 vêm de `/api/historico/resumo` (núcleo), calculados sobre o dia inteiro, não
 * sobre a consulta limitada da tela. O livro vem do backend (8081) e é append-only.
 *
 * O relatório é só consulta: quem abre quer ver o dia. Escrever no livro fica no card "Escrever
 * no livro de turno" do Histórico (`LivroTurnoHoje`), que é o único lugar de escrita.
 *
 * O PDF sai pelo navegador (Imprimir → Salvar como PDF).
 */

const PARAMETROS = [
  { chave: 'temperatura', rotulo: 'Temperatura do núcleo', unidade: '°C' },
  { chave: 'pressao', rotulo: 'Pressão primária', unidade: 'bar' },
  { chave: 'radiacao', rotulo: 'Radiação', unidade: 'mSv/h' },
  { chave: 'fluxoResfriamento', rotulo: 'Fluxo de resfriamento', unidade: 'm³/h' },
]

const STATUS = [
  { chave: 'ESTAVEL', rotulo: 'Estável', classe: 'scada-pill ok' },
  { chave: 'ATENCAO', rotulo: 'Atenção', classe: 'scada-pill warn' },
  { chave: 'CRITICO', rotulo: 'Crítico', classe: 'scada-pill crit' },
]
const STATUS_POR_CHAVE = Object.fromEntries(STATUS.map((s) => [s.chave, s]))

const ORIGEM_ROTULO = {
  NAO_IDENTIFICADO: 'ninguém logado',
  DECLARADO_PELA_UI: 'declarado pela tela',
  SESSAO_VALIDADA: 'verificado pela sessão',
}

const STATUS_EMERGENCIA = {
  ABERTA: 'Aberta',
  PROTOCOLO_ATIVO: 'Protocolo ativo',
  ENCERRADA: 'Encerrada',
}

const TIPO_EMERGENCIA = {
  SUPERAQUECIMENTO: 'Superaquecimento',
  VAZAMENTO_RADIOATIVO: 'Vazamento radioativo',
  FALHA_REFRIGERACAO: 'Falha de refrigeração',
  OUTRA: 'Outra',
}

const horaComSegundos = (iso) => new Date(iso).toLocaleTimeString('pt-BR', { hour12: false })

const dataHora = (iso) => new Date(iso).toLocaleString('pt-BR', { hour12: false, dateStyle: 'short', timeStyle: 'short' })

const diaBr = (dia) => dia.split('-').reverse().join('/')

const numero = (v) => v.toLocaleString('pt-BR', { maximumFractionDigits: 2 })

function duracao(segundos) {
  if (segundos < 60) return `${segundos} s`
  const minutos = Math.round(segundos / 60)
  if (minutos < 60) return `${minutos} min`
  return `${Math.floor(minutos / 60)} h ${String(minutos % 60).padStart(2, '0')} min`
}

/** `2:PRESSAO` → `P-PRIM-01`, o mesmo código que o T02 e o histórico exibem. */
function nomeSensor(rotulo) {
  const [id, tipo] = rotulo.split(':')
  return CODIGO_POR_ID[Number(id)] ?? CODIGO_POR_TIPO[tipo] ?? `${tipo} #${id}`
}

/** Falha vem como `R-01 2:PRESSAO` (o id do sensor se repete entre reatores). */
function nomeFalha(rotulo, mostrarReator) {
  const [reator, sensor] = rotulo.split(' ')
  return mostrarReator ? `${nomeReator(reator)} · ${nomeSensor(sensor)}` : nomeSensor(sensor)
}

/** Emergência que esteve aberta em algum momento de [inicio, fim]. */
function abertaNoDia(emergencia, inicio, fim) {
  const criada = new Date(emergencia.criadaEm)
  const encerrada = emergencia.encerradaEm ? new Date(emergencia.encerradaEm) : null
  return criada <= fim && (encerrada === null || encerrada >= inicio)
}

function Secao({ titulo, children, nota }) {
  return (
    <section style={{ marginTop: 18 }}>
      <h2 className="panel-heading">{titulo}</h2>
      {nota && <p className="scada-event-note" style={{ marginTop: 0 }}>{nota}</p>}
      {children}
    </section>
  )
}

export default function RelatorioDia({ saida, reator, onFechar, anexarGraficos, onAnexarGraficos }) {
  const [entradas, setEntradas] = useState(null)
  const [erro, setErro] = useState(null)
  const [resumo, setResumo] = useState(null)
  const [erroResumo, setErroResumo] = useState(null)
  const [emergencias, setEmergencias] = useState(null)
  const [erroEmergencias, setErroEmergencias] = useState(null)

  const geradoEm = new Date().toLocaleString('pt-BR', { hour12: false })
  const tituloReator = reator ? nomeReator(reator) : 'Todos os reatores'

  const carregarLivro = useCallback(async () => {
    setErro(null)
    try {
      const de = instanteDoDiaLocal(saida.dia, false)
      const ate = instanteDoDiaLocal(saida.dia, true)
      setEntradas(await authApi.listarLivroTurno(de, ate, reator))
    } catch (falha) {
      setErro(falha.status === 403 ? 'seu perfil não tem acesso ao livro de turno.' : falha.message)
      setEntradas(null)
    }
  }, [saida.dia, reator])

  useEffect(() => {
    carregarLivro()
  }, [carregarLivro])

  useEffect(() => {
    let ativo = true
    setResumo(null)
    setErroResumo(null)
    buscarResumoDia(saida.dia, reator)
      .then((r) => ativo && setResumo(r))
      .catch((falha) => ativo && setErroResumo(falha.message))

    setEmergencias(null)
    setErroEmergencias(null)
    const inicio = new Date(instanteDoDiaLocal(saida.dia, false))
    const fim = new Date(instanteDoDiaLocal(saida.dia, true))
    authApi.listarEmergencias()
      .then((lista) => ativo && setEmergencias(
        lista.filter((e) => abertaNoDia(e, inicio, fim)).sort((a, b) => a.criadaEm.localeCompare(b.criadaEm)),
      ))
      .catch((falha) => ativo && setErroEmergencias(
        falha.status === 403 ? 'seu perfil não tem acesso às emergências.' : falha.message,
      ))
    return () => {
      ativo = false
    }
  }, [saida.dia, reator])

  const variosReatores = !reator

  return (
    <div className="scada-card scada-relatorio" style={{ marginTop: 14 }}>
      <div className="scada-cabecalho-impressao">
        <strong>Central de Supervisão · {tituloReator}</strong>
        <span>Relatório do dia {diaBr(saida.dia)} · gerado em {geradoEm}</span>
      </div>

      <h2 className="panel-heading" style={{ marginTop: 4 }}>
        Relatório do dia · {diaBr(saida.dia)} · {tituloReator}
      </h2>
      <p className="scada-event-note" style={{ marginTop: 0 }}>
        Resumo do que o sistema registrou no dia, emergências e o livro de turno escrito pelos operadores.
      </p>

      {/* 1–3: resumo operacional calculado no núcleo */}
      {erroResumo && <div className="scada-api-error">Não foi possível carregar o resumo operacional: {erroResumo}</div>}
      {!resumo && !erroResumo && <p className="scada-lead">Carregando o resumo operacional…</p>}

      {resumo && resumo.leituras === 0 && (
        <Secao titulo="Resumo operacional">
          <p className="scada-lead">Nenhuma leitura gravada neste dia{reator ? ' neste reator' : ''}.</p>
        </Secao>
      )}

      {resumo && resumo.leituras > 0 && (
        <>
          <Secao
            titulo="Quem operou"
            nota={'Turnos na ordem em que aconteceram. "Verificado pela sessão" é o login confirmado na Central;'
              + ' trecho sem operador logado é leitura gravada sem ninguém responsável na Central.'}
          >
            {(() => {
              const semOperador = resumo.turnos.filter((t) => !t.nome)
              const leiturasSem = semOperador.reduce((total, t) => total + t.leituras, 0)
              return leiturasSem > 0 ? (
                <div className="scada-api-error" style={{ marginBottom: 10 }}>
                  {leiturasSem} de {resumo.leituras} leituras foram gravadas sem operador logado
                  ({semOperador.length} trecho{semOperador.length > 1 ? 's' : ''}).
                </div>
              ) : null
            })()}
            <div className="scada-table-wrap" style={{ maxHeight: 'none' }}>
              <table className="scada-table">
                <thead>
                  <tr>
                    <th>Início</th>
                    <th>Fim</th>
                    <th>Operador</th>
                    <th>Identificação</th>
                    <th>Leituras</th>
                  </tr>
                </thead>
                <tbody>
                  {resumo.turnos.map((t) => (
                    <tr key={`${t.nome}-${t.inicio}`}>
                      <td className="ev">{horaComSegundos(t.inicio)}</td>
                      <td className="ev">{horaComSegundos(t.fim)}</td>
                      <td>
                        {t.nome || <span className="scada-pill warn">Sem operador logado</span>}
                      </td>
                      <td>{ORIGEM_ROTULO[t.origem] ?? t.origem}</td>
                      <td>{t.leituras}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            {resumo.totalTurnos > resumo.turnos.length && (
              <p className="scada-event-note">
                Mostrando os {resumo.turnos.length} primeiros de {resumo.totalTurnos} turnos.
              </p>
            )}
          </Secao>

          <Secao
            titulo="Resumo operacional"
            nota={`${resumo.leituras} leituras entre ${horaComSegundos(resumo.primeiraLeitura)} e ${horaComSegundos(resumo.ultimaLeitura)}.`
              + ` Tempo medido entre leituras${variosReatores ? ', somado entre os reatores' : ''};`
              + ` intervalos acima de ${Math.round(resumo.lacunaSegundos / 60)} min contam como sistema parado.`}
          >
            <div style={{ display: 'flex', gap: 10, flexWrap: 'wrap', marginBottom: 12 }}>
              {STATUS.map((s) => {
                const dado = resumo.porStatus[s.chave]
                const pct = Math.round((dado.leituras / resumo.leituras) * 100)
                return (
                  <div key={s.chave} className="stat-tile">
                    <div>
                      <div className="num" style={{ fontSize: 18 }}>{pct}%</div>
                      <div className="lbl">
                        <span className={s.classe}>{s.rotulo}</span> · {duracao(dado.segundos)} · {dado.leituras} leituras
                      </div>
                    </div>
                  </div>
                )
              })}
            </div>
            <div className="scada-table-wrap" style={{ maxHeight: 'none' }}>
              <table className="scada-table">
                <thead>
                  <tr>
                    <th>Parâmetro</th>
                    <th>Mínimo</th>
                    <th>Média</th>
                    <th>Máximo</th>
                  </tr>
                </thead>
                <tbody>
                  {PARAMETROS.map((p) => {
                    const e = resumo.parametros[p.chave]
                    return (
                      <tr key={p.chave}>
                        <td>{p.rotulo}</td>
                        <td>{numero(e.minimo)} {p.unidade}</td>
                        <td>{numero(e.media)} {p.unidade}</td>
                        <td>{numero(e.maximo)} {p.unidade}</td>
                      </tr>
                    )
                  })}
                </tbody>
              </table>
            </div>
          </Secao>

          <Secao
            titulo={`Ocorrências de alarme (${resumo.totalOcorrencias})`}
            nota="Cada trecho em que o reator saiu do estável, do início ao fim."
          >
            {resumo.totalOcorrencias === 0 ? (
              <p className="scada-lead">
                {variosReatores ? 'Nenhum reator saiu do estável no dia.' : 'O reator ficou estável o dia todo.'}
              </p>
            ) : (
              <div className="scada-table-wrap" style={{ maxHeight: 'none' }}>
                <table className="scada-table">
                  <thead>
                    <tr>
                      <th>Início</th>
                      <th>Fim</th>
                      <th>Duração</th>
                      {variosReatores && <th>Reator</th>}
                      <th>Pior status</th>
                      <th>Sensores</th>
                    </tr>
                  </thead>
                  <tbody>
                    {resumo.ocorrencias.map((o) => {
                      const s = STATUS_POR_CHAVE[o.piorStatus]
                      const segundos = Math.round((new Date(o.fim) - new Date(o.inicio)) / 1000)
                      return (
                        <tr key={`${o.reatorId}-${o.inicio}`}>
                          <td className="ev">{horaComSegundos(o.inicio)}</td>
                          <td className="ev">
                            {horaComSegundos(o.fim)}
                            {o.emAndamento && <small style={{ color: 'var(--warn)', display: 'block' }}>seguia aberta no fim do dia</small>}
                          </td>
                          <td>{o.leituras === 1 ? '1 leitura' : duracao(segundos)}</td>
                          {variosReatores && <td>{nomeReator(o.reatorId)}</td>}
                          <td><span className={s?.classe ?? 'scada-pill'}>{s?.rotulo ?? o.piorStatus}</span></td>
                          <td>{o.sensores.length ? o.sensores.map(nomeSensor).join(', ') : '—'}</td>
                        </tr>
                      )
                    })}
                  </tbody>
                </table>
              </div>
            )}
            {resumo.totalOcorrencias > resumo.ocorrencias.length && (
              <p className="scada-event-note">
                Mostrando as {resumo.ocorrencias.length} primeiras de {resumo.totalOcorrencias} ocorrências.
              </p>
            )}
            <p className="scada-event-note">
              {resumo.leiturasComFalha === 0
                ? 'Nenhuma falha de sensor detectada no dia.'
                : `Falha de sensor detectada em ${resumo.leiturasComFalha} leitura(s): `
                  + resumo.sensoresComFalha.map((f) => nomeFalha(f, variosReatores)).join(', ') + '.'}
            </p>
          </Secao>
        </>
      )}

      {/* 4: emergências do backend */}
      <Secao
        titulo={`Emergências${emergencias ? ` (${emergencias.length})` : ''}`}
        nota="Emergências abertas em algum momento do dia. A emergência não registra reator, então aparece no relatório de qualquer reator."
      >
        {erroEmergencias && <div className="scada-api-error">Não foi possível carregar as emergências: {erroEmergencias}</div>}
        {emergencias && emergencias.length === 0 && <p className="scada-lead">Nenhuma emergência neste dia.</p>}
        {emergencias && emergencias.length > 0 && (
          <div className="scada-table-wrap" style={{ maxHeight: 'none' }}>
            <table className="scada-table">
              <thead>
                <tr>
                  <th>Aberta</th>
                  <th>Tipo</th>
                  <th>Descrição</th>
                  <th>Protocolo</th>
                  <th>Encerrada</th>
                  <th>Situação</th>
                </tr>
              </thead>
              <tbody>
                {emergencias.map((e) => (
                  <tr key={e.id}>
                    <td className="ev">{dataHora(e.criadaEm)}<small style={{ display: 'block', color: 'var(--dim)' }}>{e.criadaPor}</small></td>
                    <td>{TIPO_EMERGENCIA[e.tipo] ?? e.tipo}</td>
                    <td>{e.descricao}</td>
                    <td>
                      {e.protocolo ? (
                        <>
                          {e.protocolo.nome}
                          <small style={{ display: 'block', color: 'var(--dim)' }}>
                            {dataHora(e.protocoloAtivadoEm)} · {e.protocoloAtivadoPor}
                          </small>
                        </>
                      ) : '—'}
                    </td>
                    <td className="ev">
                      {e.encerradaEm ? (
                        <>
                          {dataHora(e.encerradaEm)}
                          <small style={{ display: 'block', color: 'var(--dim)' }}>{e.encerradaPor}</small>
                        </>
                      ) : '—'}
                    </td>
                    <td>
                      <span className={e.status === 'ENCERRADA' ? 'scada-pill ok' : 'scada-pill crit'}>
                        {STATUS_EMERGENCIA[e.status] ?? e.status}
                      </span>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </Secao>

      {/* 5: livro de turno */}
      <Secao
        titulo={`Livro de turno${entradas ? ` (${entradas.length})` : ''}`}
        nota={`Todas as entradas do dia${reator ? ' neste reator' : ''}, de todos os autores, na ordem em que foram escritas.`}
      >
        {erro && <div className="scada-api-error">Não foi possível carregar o livro de turno: {erro}</div>}

        {entradas && entradas.length === 0 && (
          <p className="scada-lead">Nenhum registro no livro de turno neste dia.</p>
        )}

        {entradas && entradas.length > 0 && (
          <>
            <p className="scada-event-note" style={{ marginTop: 0 }}>{resumoDoLivro(entradas)}</p>
            <TabelaLivroTurno entradas={entradas} mostrarReator={variosReatores} />
          </>
        )}
      </Secao>

      <div className="scada-actions scada-nao-imprimir" style={{ marginTop: 14 }}>
        <button type="button" className="scada-btn scada-btn-green" onClick={() => window.print()}>
          Imprimir / Salvar PDF
        </button>
        <button type="button" className="scada-btn" onClick={onFechar}>
          Fechar relatório
        </button>
        <label className="scada-opcao">
          <input
            type="checkbox"
            checked={anexarGraficos}
            onChange={(e) => onAnexarGraficos(e.target.checked)}
          />
          <span>Anexar gráficos ao PDF</span>
        </label>
      </div>

      <p className="scada-rodape-impressao">
        Central de Supervisão — Usina Nuclear · AL0343 Resolução de Problemas IV · resumo calculado
        sobre o histórico gravado · livro de turno append-only, atribuído pela sessão autenticada
      </p>
    </div>
  )
}
