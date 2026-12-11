import React, { useState } from 'react'
import {
  KeyboardAvoidingView,
  Platform,
  ScrollView,
  StyleSheet,
  Text,
} from 'react-native'
import { useAuth } from '../auth/AuthContext'
import { isApiError } from '../api/client'
import { colors } from '../theme'
import { ErrorBanner, Field, GhostButton, PrimaryButton } from '../components/ui'

const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/

function validate(form) {
  const errors = {}
  if (form.displayName.trim().length < 2 || form.displayName.trim().length > 80) {
    errors.displayName = 'Le nom doit contenir entre 2 et 80 caracteres.'
  }
  if (!EMAIL_PATTERN.test(form.email.trim())) {
    errors.email = 'Format d’email invalide.'
  }
  if (form.password.length < 10 || form.password.length > 128) {
    errors.password = 'Le mot de passe doit contenir entre 10 et 128 caracteres.'
  } else if (!/[A-Za-z]/.test(form.password) || !/\d/.test(form.password)) {
    errors.password = 'Le mot de passe doit contenir au moins une lettre et un chiffre.'
  }
  if (form.confirmPassword !== form.password) {
    errors.confirmPassword = 'Les mots de passe ne correspondent pas.'
  }
  return errors
}

export default function RegisterScreen({ onSwitchToLogin }) {
  const { register } = useAuth()
  const [form, setForm] = useState({
    displayName: '',
    email: '',
    password: '',
    confirmPassword: '',
  })
  const [fieldErrors, setFieldErrors] = useState({})
  const [error, setError] = useState(null)
  const [busy, setBusy] = useState(false)

  const update = (field) => (value) =>
    setForm((current) => ({ ...current, [field]: value }))

  const submit = async () => {
    setError(null)
    const errors = validate(form)
    setFieldErrors(errors)
    if (Object.keys(errors).length > 0) {
      return
    }
    setBusy(true)
    try {
      await register({
        displayName: form.displayName.trim(),
        email: form.email.trim(),
        password: form.password,
      })
    } catch (caught) {
      if (isApiError(caught)) {
        const violations = {}
        ;(caught.violations || []).forEach((violation) => {
          if (violation.field) {
            violations[violation.field] = violation.message
          }
        })
        setFieldErrors(violations)
        setError(caught)
      } else {
        setError({ message: 'Inscription impossible. Reessayez.' })
      }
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
        <Text style={styles.eyebrow}>Premiere visite</Text>
        <Text style={styles.title}>Creer un compte</Text>
        <Text style={styles.subtitle}>Vos notebooks restent prives et isoles par compte.</Text>

        <ErrorBanner title="Inscription impossible" error={error} />

        <Field
          label="Nom affiche"
          value={form.displayName}
          onChangeText={update('displayName')}
          autoComplete="name"
          placeholder="Marie Curie"
          editable={!busy}
          error={fieldErrors.displayName}
        />
        <Field
          label="Email"
          value={form.email}
          onChangeText={update('email')}
          autoCapitalize="none"
          autoCorrect={false}
          keyboardType="email-address"
          autoComplete="email"
          placeholder="vous@universite.fr"
          editable={!busy}
          error={fieldErrors.email}
        />
        <Field
          label="Mot de passe"
          value={form.password}
          onChangeText={update('password')}
          secureTextEntry
          autoComplete="new-password"
          placeholder="10 caracteres minimum"
          editable={!busy}
          error={fieldErrors.password}
          hint="Au moins une lettre et un chiffre."
        />
        <Field
          label="Confirmer le mot de passe"
          value={form.confirmPassword}
          onChangeText={update('confirmPassword')}
          secureTextEntry
          autoComplete="new-password"
          placeholder="••••••••••"
          editable={!busy}
          error={fieldErrors.confirmPassword}
        />
        <PrimaryButton
          title={busy ? 'Creation…' : 'Creer mon compte'}
          onPress={submit}
          loading={busy}
        />
        <GhostButton title="Deja inscrit ? Se connecter" onPress={onSwitchToLogin} disabled={busy} />
      </ScrollView>
    </KeyboardAvoidingView>
  )
}

const styles = StyleSheet.create({
  flex: { flex: 1, backgroundColor: colors.bg },
  container: { padding: 24, paddingTop: 56 },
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
