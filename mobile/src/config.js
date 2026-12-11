const { Platform } = require('react-native')

// Sur l'emulateur Android, localhost designe l'appareil virtuel lui-meme :
// 10.0.2.2 pointe vers la machine hote. Sur un appareil physique, definir
// EXPO_PUBLIC_API_BASE_URL avec l'IP LAN de la machine (voir .env.example).
const fromEnv = process.env.EXPO_PUBLIC_API_BASE_URL

const API_BASE_URL = (
  fromEnv ||
  (Platform.OS === 'android' ? 'http://10.0.2.2:8080' : 'http://localhost:8080')
).replace(/\/$/, '')

module.exports = { API_BASE_URL }
