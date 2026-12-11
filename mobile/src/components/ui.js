import React from 'react'
import {
  ActivityIndicator,
  Pressable,
  StyleSheet,
  Text,
  TextInput,
  View,
} from 'react-native'
import { colors, toneColors } from '../theme'

export function Badge({ tone = 'neutral', label }) {
  const palette = toneColors[tone] || toneColors.neutral
  return (
    <View style={[styles.badge, { backgroundColor: palette.bg }]}>
      <Text style={[styles.badgeText, { color: palette.fg }]}>{label}</Text>
    </View>
  )
}

export function ErrorBanner({ title = 'Une erreur est survenue', error }) {
  if (!error) return null
  const message = error.message || 'Reessayez.'
  const violations = error.violations || []
  return (
    <View style={styles.errorBanner} accessibilityRole="alert">
      <Text style={styles.errorTitle}>{title}</Text>
      <Text style={styles.errorMessage}>{message}</Text>
      {violations.map((violation, index) => (
        <Text key={`${violation.field || 'champ'}-${index}`} style={styles.errorViolation}>
          {violation.field ? `${violation.field} : ` : ''}
          {violation.message}
        </Text>
      ))}
      {error.traceId && error.traceId !== '-' ? (
        <Text style={styles.errorTrace}>Trace : {error.traceId}</Text>
      ) : null}
    </View>
  )
}

export function Field({ label, error, hint, ...inputProps }) {
  return (
    <View style={styles.field}>
      <Text style={styles.fieldLabel}>{label}</Text>
      <TextInput
        style={[styles.input, error ? styles.inputInvalid : null]}
        placeholderTextColor={colors.muted}
        {...inputProps}
      />
      {error ? (
        <Text style={styles.fieldError}>{error}</Text>
      ) : hint ? (
        <Text style={styles.fieldHint}>{hint}</Text>
      ) : null}
    </View>
  )
}

export function PrimaryButton({ title, onPress, disabled, loading, style }) {
  return (
    <Pressable
      style={[styles.primaryButton, disabled || loading ? styles.buttonDisabled : null, style]}
      onPress={onPress}
      disabled={disabled || loading}
      accessibilityRole="button"
      accessibilityState={{ disabled: Boolean(disabled || loading) }}
    >
      {loading ? (
        <ActivityIndicator color="#fff" size="small" />
      ) : (
        <Text style={styles.primaryButtonText}>{title}</Text>
      )}
    </Pressable>
  )
}

export function GhostButton({ title, onPress, disabled, danger, style }) {
  return (
    <Pressable
      style={[styles.ghostButton, style]}
      onPress={onPress}
      disabled={disabled}
      accessibilityRole="button"
    >
      <Text style={[styles.ghostButtonText, danger ? styles.dangerText : null, disabled ? styles.buttonDisabledText : null]}>
        {title}
      </Text>
    </Pressable>
  )
}

export function EmptyState({ icon = '◇', title, description, children }) {
  return (
    <View style={styles.empty}>
      <Text style={styles.emptyIcon}>{icon}</Text>
      <Text style={styles.emptyTitle}>{title}</Text>
      {description ? <Text style={styles.emptyDescription}>{description}</Text> : null}
      {children}
    </View>
  )
}

export function LoadingView({ label = 'Chargement…' }) {
  return (
    <View style={styles.loading}>
      <ActivityIndicator size="large" color={colors.primary} />
      <Text style={styles.loadingText}>{label}</Text>
    </View>
  )
}

const styles = StyleSheet.create({
  badge: {
    alignSelf: 'flex-start',
    borderRadius: 999,
    paddingHorizontal: 9,
    paddingVertical: 3,
  },
  badgeText: {
    fontSize: 11,
    fontWeight: '700',
  },
  errorBanner: {
    backgroundColor: colors.dangerSoft,
    borderColor: '#f0c4be',
    borderWidth: 1,
    borderRadius: 12,
    padding: 12,
    marginBottom: 12,
  },
  errorTitle: {
    fontWeight: '800',
    color: '#6f1b16',
    marginBottom: 3,
  },
  errorMessage: {
    color: '#6f1b16',
    fontSize: 13,
  },
  errorViolation: {
    color: '#6f1b16',
    fontSize: 12,
    marginTop: 2,
  },
  errorTrace: {
    color: '#6f1b16',
    opacity: 0.7,
    fontSize: 11,
    marginTop: 4,
  },
  field: {
    marginBottom: 14,
  },
  fieldLabel: {
    fontSize: 13,
    fontWeight: '700',
    color: colors.muted,
    marginBottom: 6,
  },
  input: {
    backgroundColor: colors.surface,
    borderWidth: 1,
    borderColor: colors.lineStrong,
    borderRadius: 10,
    paddingHorizontal: 12,
    paddingVertical: 10,
    fontSize: 15,
    color: colors.ink,
  },
  inputInvalid: {
    borderColor: colors.danger,
  },
  fieldError: {
    color: colors.danger,
    fontSize: 12,
    fontWeight: '600',
    marginTop: 4,
  },
  fieldHint: {
    color: colors.muted,
    fontSize: 12,
    marginTop: 4,
  },
  primaryButton: {
    backgroundColor: colors.primary,
    borderRadius: 10,
    paddingVertical: 12,
    paddingHorizontal: 16,
    alignItems: 'center',
    justifyContent: 'center',
    minHeight: 44,
  },
  primaryButtonText: {
    color: '#fff',
    fontWeight: '700',
    fontSize: 15,
  },
  ghostButton: {
    borderRadius: 10,
    paddingVertical: 10,
    paddingHorizontal: 12,
    alignItems: 'center',
    justifyContent: 'center',
    minHeight: 40,
  },
  ghostButtonText: {
    color: colors.muted,
    fontWeight: '700',
    fontSize: 14,
  },
  dangerText: {
    color: colors.danger,
  },
  buttonDisabled: {
    opacity: 0.55,
  },
  buttonDisabledText: {
    opacity: 0.55,
  },
  empty: {
    alignItems: 'center',
    borderWidth: 1.5,
    borderStyle: 'dashed',
    borderColor: colors.lineStrong,
    borderRadius: 16,
    padding: 24,
    marginTop: 12,
  },
  emptyIcon: {
    fontSize: 28,
    color: colors.primary,
    marginBottom: 8,
  },
  emptyTitle: {
    fontSize: 17,
    fontWeight: '700',
    color: colors.ink,
    textAlign: 'center',
    marginBottom: 6,
  },
  emptyDescription: {
    color: colors.muted,
    textAlign: 'center',
    fontSize: 13,
    lineHeight: 19,
  },
  loading: {
    flex: 1,
    alignItems: 'center',
    justifyContent: 'center',
    padding: 32,
    gap: 12,
  },
  loadingText: {
    color: colors.muted,
    fontSize: 14,
  },
})
