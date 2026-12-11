const colors = {
  bg: '#f5f1e6',
  surface: '#fffdf8',
  surface2: '#efe9db',
  ink: '#1f2433',
  muted: '#6d7285',
  line: '#ddd5c3',
  lineStrong: '#c8bfa9',
  primary: '#2f3b8f',
  primaryDark: '#232c6e',
  primarySoft: '#e4e7f8',
  accent: '#f0b429',
  accentSoft: '#fdf1cf',
  success: '#177a5b',
  successSoft: '#e2f4ec',
  danger: '#b3261e',
  dangerSoft: '#fbe9e7',
  warning: '#9a6407',
  warningSoft: '#fbf0d5',
  progress: '#2f6fa8',
  progressSoft: '#e3eef8',
}

const toneColors = {
  success: { bg: colors.successSoft, fg: colors.success },
  danger: { bg: colors.dangerSoft, fg: colors.danger },
  warning: { bg: colors.warningSoft, fg: colors.warning },
  progress: { bg: colors.progressSoft, fg: colors.progress },
  neutral: { bg: colors.surface2, fg: colors.muted },
}

module.exports = { colors, toneColors }
