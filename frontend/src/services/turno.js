import { useEffect, useState } from 'react'
import { API_BASE_URL } from '../api/estado.js'

/**
 * Issue #115 — turno do operador no histórico, confirmado pela sessão.
 *
 * Enquanto o usuário está na Central, a tela chama `POST /api/turno/sessao` no núcleo com o cookie
 * da sessão (`credentials: 'include'`). O núcleo confere esse cookie na Central (`/api/auth/me`) e
 * só então grava o nome — que vem da Central, não daqui. Renova a cada 30 s: o turno vence no
 * núcleo em 90 s sem renovação (navegador fechado sem "Sair").
 */

const RENOVAR_A_CADA_MS = 30_000

async function assumir() {
  const resposta = await fetch(`${API_BASE_URL}/api/turno/sessao`, { method: 'POST', credentials: 'include' })
  if (!resposta.ok) {
    const corpo = await resposta.json().catch(() => ({}))
    throw new Error(corpo.erro ?? `núcleo respondeu ${resposta.status}`)
  }
  return resposta.json()
}

/** Fim do turno ao clicar "Sair" (antes do logout, enquanto a tela ainda sabe quem é). */
export async function liberarTurno() {
  await fetch(`${API_BASE_URL}/api/turno/liberar`, { method: 'POST' }).catch(() => {})
}

/** `{ registrado, erro }` — o cabeçalho avisa se as leituras não estão saindo com o nome. */
export function useTurnoDaSessao() {
  const [situacao, setSituacao] = useState({ registrado: false, erro: null })

  useEffect(() => {
    let ativo = true
    const renovar = () =>
      assumir()
        .then(() => ativo && setSituacao({ registrado: true, erro: null }))
        .catch((falha) => ativo && setSituacao({ registrado: false, erro: falha.message }))
    renovar()
    const intervalo = setInterval(renovar, RENOVAR_A_CADA_MS)
    return () => {
      ativo = false
      clearInterval(intervalo)
    }
  }, [])

  return situacao
}
