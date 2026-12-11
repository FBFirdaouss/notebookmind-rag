import React, { useState } from 'react'
import {
  KeyboardAvoidingView,
  Platform,
  ScrollView,
  StyleSheet,
  Text,
  View,
} from 'react-native'
import { useAuth } from '../auth/AuthContext'
import { isApiError } from '../api/client'
import { colors } from '../theme'
import { ErrorBanner, Field, GhostButton, PrimaryButton } from '../components/ui'

export default function LoginScreen({ onSwitchToRegister }) {
  const { login } = useAuth()
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState(null)

  const submit = async () => {
    setError(null)
    if (!email.trim() || !password) {
      setError({ message: 'Renseignez votre email et votre mot de passe.' })
      return
    }
    setBusy(true)
    try {
      await login({ email: email.trim(), password })
    } catch (caught) {
      setError(isApiError(caught) ? caught : { message: 'Connexion impossible. Reessayez.' })
    } finally {
      setBusy(false)
    }
  }

  return (
    <KeyboardAvoidingView
      style={styles.flex}
      behavior={Platform.OS === 'ios' ? 'padding' : undefined}
    >
      <ScrollView contentContainerStyle={styles.container} keyboardShouldPersistTaps="handled">
        <Text style={styles.eyebrow}>Bon retour</Text>
        <Text style={styles.title}>Connexion</Text>
        <Text style={styles.subtitle}>Retrouvez vos notebooks et vos conversations.</Text>

        <ErrorBanner title="Connexion refusee" error={error} />

        <Field
          label="Email"
          value={email}
          onChangeText={setEmail}
          autoCapitalize="none"
          autoCorrect={false}
          keyboardType="email-address"
          autoComplete="email"
          placeholder="vous@universite.fr"
          editable={!busy}
          returnKeyType="next"
        />
        <Field
          label="Mot de passe"
          value={password}
          onChangeText={setPassword}
          secureTextEntry
          autoComplete="current-password"
          placeholder="••••••••••"
          editable={!busy}
          returnKeyType="done"
          onSubmitEditing={submit}
        />
        <PrimaryButton title={busy ? 'Connexion…' : 'Se connecter'} onPress={submit} loading={busy} />
        <GhostButton
          title="Pas encore de compte ? Creer un compte"
          onPress={onSwitchToRegister}
          disabled={busy}
        />
      </ScrollView>
    </KeyboardAvoidingView>
  )
}

const styles = StyleSheet.create({
  flex: { flex: 1, backgroundColor: colors.bg },
  container: { padding: 24, paddingTop: 64 },
  eyebrow: {
    color: colors.warning,
    fontWeight: '800',
    letterSpacing: 1.4,
    fontSize: 12,
    textTransform: 'uppercase',
    marginBottom: 8,
  },
  title: { fontSize: 32, fontWeight: '800', color: colors.ink, marginBottom: 6 },
  subtitle: { color: colors.muted, fontSize: 15, marginBottom: 24 },
})
