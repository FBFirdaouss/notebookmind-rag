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
    errors.displayName = 'The name must be between 2 and 80 characters.'
  }
  if (!EMAIL_PATTERN.test(form.email.trim())) {
    errors.email = 'Invalid email format.'
  }
  if (form.password.length < 10 || form.password.length > 128) {
    errors.password = 'The password must be between 10 and 128 characters.'
  } else if (!/[A-Za-z]/.test(form.password) || !/\d/.test(form.password)) {
    errors.password = 'The password must contain at least one letter and one digit.'
  }
  if (form.confirmPassword !== form.password) {
    errors.confirmPassword = 'Passwords do not match.'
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
        setError({ message: 'Registration failed. Please try again.' })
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
        <Text style={styles.subtitle}>Your notebooks stay private and isolated per account.</Text>

        <ErrorBanner title="Registration failed" error={error} />

        <Field
          label="Display name"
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
          placeholder="you@university.edu"
          editable={!busy}
          error={fieldErrors.email}
        />
        <Field
          label="Password"
          value={form.password}
          onChangeText={update('password')}
          secureTextEntry
          autoComplete="new-password"
          placeholder="10 characters minimum"
          editable={!busy}
          error={fieldErrors.password}
          hint="At least one letter and one digit."
        />
        <Field
          label="Confirm password"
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
