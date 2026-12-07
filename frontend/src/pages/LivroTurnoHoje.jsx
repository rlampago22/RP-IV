import { useCallback, useEffect, useState } from 'react'
import { instanteDoDiaLocal } from '../api/historico.js'
import TabelaLivroTurno, { TIPOS_LIVRO, horaCurta, resumoDoLivro } from '../components/TabelaLivroTurno.jsx'
import { nomeReator } from '../data/reatores.js'
import { authApi } from '../services/authApi.js'
import { useEstado } from '../state/EstadoContext.jsx'

/**
 * Card "Escrever no livro de turno" do Histórico (issue #115) — o único lugar onde se escreve.
 *
 * Fica separado do relatório de propósito: o relatório é consulta (montado com o que o sistema
 * registrou + o livro), e misturar formulário nele confundia quem só queria ver um dia. Aqui é
 * sempre o livro de **hoje**: registro novo é do momento em que é escrito.
 *
 * O autor é quem está logado (o servidor tira da sessão). Nada se edita nem se apaga: "Corrigir"
 * grava uma entrada nova que aponta a anterior.
 */

const TEXTO_MAXIMO = 1000
const ENTRADA_VAZIA = { tipo: 'AVISO', texto: '', destinatario: '', corrigeId: null }

/** Dia local de hoje em AAAA-MM-DD. */
export function hojeLocal() {
  const agora = new Date()
  const doisDigitos = (n) => String(n).padStart(2, '0')
  return `${agora.getFullYear()}-${doisDigitos(agora.getMonth() + 1)}-${doisDigitos(agora.getDate())}`
}

export default function LivroTurnoHoje({ reator, onVerRelatorio }) {
  const { estado } = useEstado()
  const reatoresDisponiveis = (estado?.reatores ?? []).map((r) => r.id)
  const hoje = hojeLocal()

  const [entradas, setEntradas] = useState(null)
  const [semAcesso, setSemAcesso] = useState(false)
  const [erro, setErro] = useState(null)
  const [nova, setNova] = useState(ENTRADA_VAZIA)
  const [reatorNovo, setReatorNovo] = useState(reator ?? '')
  const [gravando, setGravando] = useState(false)
  const [erroGravacao, setErroGravacao] = useState(null)
  const [gravadoAgora, setGravadoAgora] = useState(null)
  const [listaAberta, setListaAberta] = useState(false)

  const carregar = useCallback(async () => {
    setErro(null)
    try {
      setEntradas(await authApi.listarLivroTurno(
        instanteDoDiaLocal(hoje, false), instanteDoDiaLocal(hoje, true), reator))
      setSemAcesso(false)
    } catch (falha) {
      setEntradas(null)
      if (falha.status === 403) setSemAcesso(true)
      else setErro(falha.message)
    }
  }, [hoje, reator])

  useEffect(() => {
    carregar()
  }, [carregar])

  useEffect(() => {
    setReatorNovo(reator ?? '')
  }, [reator])

  function alterar(campo, valor) {
    setNova((atual) => ({ ...atual, [campo]: valor }))
  }

  function corrigir(entrada) {
    setNova({ tipo: entrada.tipo, texto: '', destinatario: '', corrigeId: entrada.id })
    setReatorNovo(entrada.reatorId)
    setErroGravacao(null)
    setGravadoAgora(null)
  }

  function cancelar() {
    setNova(ENTRADA_VAZIA)
    setReatorNovo(reator ?? '')
    setErroGravacao(null)
  }

  async function registrar(evento) {
    evento.preventDefault()
    setGravando(true)
    setErroGravacao(null)
    setGravadoAgora(null)
    try {
      const gravada = await authApi.registrarLivroTurno({
        reatorId: reatorNovo,
        tipo: nova.tipo,
        texto: nova.texto,
        destinatario: nova.tipo === 'PASSAGEM_TURNO' ? nova.destinatario : null,
        corrigeId: nova.corrigeId,
      })
      setGravadoAgora(gravada)
      cancelar()
      await carregar()
    } catch (falha) {
      setErroGravacao(
        falha.status === 403
          ? 'Seu perfil não pode escrever no livro de turno (só operação, supervisão e administração).'
          : falha.message,
      )
    } finally {
      setGravando(false)
    }
  }

  const corrigindo = nova.corrigeId != null ? (entradas ?? []).find((e) => e.id === nova.corrigeId) : null
  const diaBr = hoje.split('-').reverse().join('/')

  return (
    <div className="scada-card scada-filtros">
      <h2 className="panel-heading">
        Escrever no livro de turno · hoje {diaBr}{reator ? ` · ${nomeReator(reator)}` : ''}
      </h2>

      {semAcesso ? (
        <p className="scada-event-note">
          Seu perfil não escreve no livro de turno (só operação, supervisão e administração).
        </p>
      ) : (
        <>
          <form onSubmit={registrar}>
            {corrigindo && (
              <div className="scada-placeholder" style={{ marginBottom: 10 }}>
                Corrigindo o registro das {horaCurta(corrigindo.registradoEm)} (#{corrigindo.id}): “{corrigindo.texto}”.
                A correção entra como registro novo; o original continua visível.
              </div>
            )}
            <div className="scada-filtro-linha">
              <label className="scada-campo">
                <span>Tipo</span>
                <select value={nova.tipo} onChange={(e) => alterar('tipo', e.target.value)}>
                  {TIPOS_LIVRO.map((t) => (
                    <option key={t.valor} value={t.valor}>{t.rotulo}</option>
                  ))}
                </select>
              </label>
              {!reator && (
                <label className="scada-campo">
                  <span>Reator</span>
                  <select value={reatorNovo} onChange={(e) => setReatorNovo(e.target.value)} required>
                    <option value="" disabled>escolha o reator</option>
                    {reatoresDisponiveis.map((id) => (
                      <option key={id} value={id}>{nomeReator(id)}</option>
                    ))}
                  </select>
                </label>
              )}
              {nova.tipo === 'PASSAGEM_TURNO' && (
                <label className="scada-campo">
                  <span>Turno passado para</span>
                  <input
                    type="text"
                    maxLength={160}
                    placeholder="quem assume"
                    value={nova.destinatario}
                    onChange={(e) => alterar('destinatario', e.target.value)}
                  />
                </label>
              )}
            </div>
            <label className="scada-campo" style={{ display: 'block' }}>
              <span>Registro ({nova.texto.length}/{TEXTO_MAXIMO})</span>
              <textarea
                rows={3}
                maxLength={TEXTO_MAXIMO}
                required
                placeholder="O que aconteceu, o que foi feito, o que fica pendente"
                style={{ width: '100%' }}
                value={nova.texto}
                onChange={(e) => alterar('texto', e.target.value)}
              />
            </label>
            {erroGravacao && <div className="scada-api-error">{erroGravacao}</div>}
            {gravadoAgora && (
              <p className="scada-event-note" style={{ color: 'var(--ok)' }}>
                Registrado às {horaCurta(gravadoAgora.registradoEm)} em nome de {gravadoAgora.autorNome}.
              </p>
            )}
            <div className="scada-actions">
              <button
                type="submit"
                className="scada-btn scada-btn-amber"
                disabled={gravando || !nova.texto.trim() || !reatorNovo}
              >
                {gravando ? 'Registrando…' : corrigindo ? 'Registrar correção' : 'Registrar no livro'}
              </button>
              {corrigindo && (
                <button type="button" className="scada-btn" onClick={cancelar}>
                  Cancelar correção
                </button>
              )}
            </div>
          </form>

          {erro && <div className="scada-api-error">Não foi possível carregar o livro de hoje: {erro}</div>}

          {entradas && (
            <div style={{ marginTop: 12 }}>
              <div className="scada-actions">
                <button
                  type="button"
                  className="scada-btn"
                  disabled={entradas.length === 0}
                  onClick={() => setListaAberta((aberta) => !aberta)}
                >
                  {entradas.length === 0
                    ? 'Nenhum registro hoje'
                    : `${listaAberta ? 'Ocultar' : 'Ver'} os ${entradas.length} registro(s) de hoje`}
                </button>
                <button type="button" className="scada-btn" onClick={() => onVerRelatorio(hoje)}>
                  Ver relatório de hoje →
                </button>
              </div>
              {entradas.length > 0 && (
                <p className="scada-event-note">{resumoDoLivro(entradas)}</p>
              )}
              {listaAberta && entradas.length > 0 && (
                <TabelaLivroTurno
                  entradas={entradas}
                  mostrarReator={!reator}
                  onCorrigir={corrigir}
                  corrigindoId={nova.corrigeId}
                />
              )}
            </div>
          )}

          <p className="scada-event-note">
            O registro sai com o seu nome (da sessão) e não pode ser editado nem apagado depois. Para
            corrigir, abra os registros de hoje e use "Corrigir".
          </p>
        </>
      )}
    </div>
  )
}
