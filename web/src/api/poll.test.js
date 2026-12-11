import { describe, expect, it, vi } from 'vitest'
import { pollMessage } from './poll.js'

describe('pollMessage', () => {
  it('suit un message jusqu’a un statut terminal', async () => {
    const fetchMessage = vi
      .fn()
      .mockResolvedValueOnce({ id: 'm', processing: true, status: 'GENERATING' })
      .mockResolvedValueOnce({ id: 'm', processing: true, status: 'GENERATING' })
      .mockResolvedValueOnce({ id: 'm', processing: false, status: 'COMPLETED' })
    const onUpdate = vi.fn()

    const message = await pollMessage({
      conversationId: 'c',
      messageId: 'm',
      fetchMessage,
      onUpdate,
      intervalMs: 1,
    })

    expect(message).toMatchObject({ status: 'COMPLETED', processing: false })
    expect(fetchMessage).toHaveBeenCalledTimes(3)
    expect(onUpdate).toHaveBeenCalledTimes(3)
    expect(fetchMessage).toHaveBeenCalledWith('c', 'm', undefined)
  })

  it('propage une erreur de rechauffement', async () => {
    const fetchMessage = vi.fn().mockRejectedValue(new Error('serveur indisponible'))

    await expect(
      pollMessage({
        conversationId: 'c',
        messageId: 'm',
        fetchMessage,
        intervalMs: 1,
      }),
    ).rejects.toThrow('serveur indisponible')
  })

  it('s’arrete quand le signal est annule', async () => {
    const controller = new AbortController()
    const fetchMessage = vi.fn().mockResolvedValue({
      id: 'm',
      processing: true,
      status: 'RETRIEVING',
    })
    const onUpdate = vi.fn()

    const promise = pollMessage({
      conversationId: 'c',
      messageId: 'm',
      fetchMessage,
      onUpdate,
      intervalMs: 50,
      signal: controller.signal,
    })
    controller.abort()

    await expect(promise).rejects.toMatchObject({ name: 'AbortError' })
  })
})
