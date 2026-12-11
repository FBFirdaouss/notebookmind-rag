const { pollMessage } = require('./poll')

describe('pollMessage', () => {
  it('suit un message jusqu’a un statut terminal', async () => {
    const responses = [
      { id: 'm', processing: true, status: 'GENERATING' },
      { id: 'm', processing: true, status: 'GENERATING' },
      { id: 'm', processing: false, status: 'COMPLETED' },
    ]
    let calls = 0
    const updates = []
    const fetchMessage = async (conversationId, messageId, signal) => {
      expect(conversationId).toBe('c')
      expect(messageId).toBe('m')
      expect(signal).toBeUndefined()
      const response = responses[calls]
      calls += 1
      return response
    }

    const message = await pollMessage({
      conversationId: 'c',
      messageId: 'm',
      fetchMessage,
      onUpdate: (update) => updates.push(update),
      intervalMs: 1,
    })

    expect(message).toMatchObject({ status: 'COMPLETED', processing: false })
    expect(calls).toBe(3)
    expect(updates).toHaveLength(3)
  })

  it('propage une erreur de suivi', async () => {
    const fetchMessage = async () => {
      throw new Error('serveur indisponible')
    }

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
    const fetchMessage = async () => ({
      id: 'm',
      processing: true,
      status: 'RETRIEVING',
    })

    const promise = pollMessage({
      conversationId: 'c',
      messageId: 'm',
      fetchMessage,
      intervalMs: 50,
      signal: controller.signal,
    })
    controller.abort()

    await expect(promise).rejects.toMatchObject({ name: 'AbortError' })
  })
})
