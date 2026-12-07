import { nomeReator } from '../data/reatores.js'

/**
 * Tabela do livro de turno (issue #115), compartilhada pelo relatório do dia (só leitura) e pelo
 * card "Escrever no livro de turno" (com "Corrigir").
 *
 * Append-only: uma correção é uma entrada nova com `corrigeId`; a original continua na tabela,
 * esmaecida e marcada com quem corrigiu.
 */

export const TIPOS_LIVRO = [
  { valor: 'PASSAGEM_TURNO', rotulo: 'Passagem de turno', classe: 'scada-pill' },
  { valor: 'MOTIVO_ALERTA', rotulo: 'Motivo de alerta', classe: 'scada-pill warn' },
  { valor: 'TESTE_REALIZADO', rotulo: 'Teste realizado', classe: 'scada-pill ok' },
  { valor: 'AVISO', rotulo: 'Aviso', classe: 'scada-pill purple' },
]
const TIPO_POR_VALOR = Object.fromEntries(TIPOS_LIVRO.map((t) => [t.valor, t]))

export const horaCurta = (iso) =>
  new Date(iso).toLocaleTimeString('pt-BR', { hour: '2-digit', minute: '2-digit', hour12: false })

/** "2 avisos · 1 passagem de turno · 1 corrigido(s)" — vazio se não houver entradas. */
export function resumoDoLivro(entradas) {
  const partes = TIPOS_LIVRO
    .map((t) => ({ ...t, total: entradas.filter((e) => e.tipo === t.valor).length }))
    .filter((t) => t.total > 0)
    .map((t) => `${t.total} ${t.rotulo.toLowerCase()}`)
  const corrigidas = new Set(entradas.filter((e) => e.corrigeId != null).map((e) => e.corrigeId)).size
  if (corrigidas > 0) partes.push(`${corrigidas} corrigido(s)`)
  return partes.join(' · ')
}

export default function TabelaLivroTurno({ entradas, mostrarReator, onCorrigir, corrigindoId }) {
  const corrigidaPor = Object.fromEntries(
    entradas.filter((e) => e.corrigeId != null).map((e) => [e.corrigeId, e]),
  )
  return (
    <div className="scada-table-wrap" style={{ maxHeight: 'none' }}>
      <table className="scada-table">
        <thead>
          <tr>
            <th>Hora</th>
            {mostrarReator && <th>Reator</th>}
            <th>Tipo</th>
            <th>Autor</th>
            <th>Registro</th>
            {onCorrigir && <th className="scada-nao-imprimir" />}
          </tr>
        </thead>
        <tbody>
          {entradas.map((entrada) => {
            const tipo = TIPO_POR_VALOR[entrada.tipo]
            const correcao = corrigidaPor[entrada.id]
            return (
              <tr key={entrada.id} style={correcao ? { opacity: 0.6 } : undefined}>
                <td className="ev">{horaCurta(entrada.registradoEm)}</td>
                {mostrarReator && <td>{nomeReator(entrada.reatorId)}</td>}
                <td>
                  <span className={tipo?.classe ?? 'scada-pill'}>{tipo?.rotulo ?? entrada.tipo}</span>
                </td>
                <td>
                  {entrada.autorNome}
                  {entrada.destinatario && ` → ${entrada.destinatario}`}
                </td>
                <td>
                  {entrada.corrigeId != null && (
                    <small style={{ color: 'var(--warn)', display: 'block' }}>
                      Correção do registro #{entrada.corrigeId}
                    </small>
                  )}
                  {entrada.texto}
                  {correcao && (
                    <small style={{ color: 'var(--dim)', display: 'block' }}>
                      Corrigido às {horaCurta(correcao.registradoEm)} por {correcao.autorNome} (registro #{correcao.id})
                    </small>
                  )}
                </td>
                {onCorrigir && (
                  <td className="scada-nao-imprimir">
                    <button
                      type="button"
                      className="scada-btn"
                      disabled={corrigindoId === entrada.id}
                      onClick={() => onCorrigir(entrada)}
                    >
                      Corrigir
                    </button>
                  </td>
                )}
              </tr>
            )
          })}
        </tbody>
      </table>
    </div>
  )
}
