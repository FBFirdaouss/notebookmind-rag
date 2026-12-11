const SecureStore = require('expo-secure-store')

const STORAGE_KEY = 'notebookmind.auth'

module.exports = {
  async load() {
    return SecureStore.getItemAsync(STORAGE_KEY)
  },
  async save(value) {
    await SecureStore.setItemAsync(STORAGE_KEY, value)
  },
  async clear() {
    await SecureStore.deleteItemAsync(STORAGE_KEY)
  },
}
