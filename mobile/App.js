import React, { useState } from 'react'
import { SafeAreaView, StyleSheet, View } from 'react-native'
import { StatusBar } from 'expo-status-bar'
import { AuthProvider, useAuth } from './src/auth/AuthContext'
import LoginScreen from './src/screens/LoginScreen'
import RegisterScreen from './src/screens/RegisterScreen'
import DashboardScreen from './src/screens/DashboardScreen'
import NotebookScreen from './src/screens/NotebookScreen'
import { LoadingView } from './src/components/ui'
import { colors } from './src/theme'

function RootNavigator() {
  const { status, user, logout } = useAuth()
  const [authMode, setAuthMode] = useState('login')
  const [route, setRoute] = useState({ name: 'dashboard' })

  if (status === 'loading') {
    return <LoadingView label="Ouverture de votre espace…" />
  }

  if (status !== 'authenticated') {
    return authMode === 'login' ? (
      <LoginScreen onSwitchToRegister={() => setAuthMode('register')} />
    ) : (
      <RegisterScreen onSwitchToLogin={() => setAuthMode('login')} />
    )
  }

  return (
    <View style={styles.flex}>
      {route.name === 'notebook' ? (
        <NotebookScreen
          notebookId={route.notebookId}
          onBack={() => setRoute({ name: 'dashboard' })}
        />
      ) : (
        <DashboardScreen
          user={user}
          onLogout={logout}
          onOpenNotebook={(notebookId) => setRoute({ name: 'notebook', notebookId })}
        />
      )}
    </View>
  )
}

export default function App() {
  return (
    <SafeAreaView style={styles.safe}>
      <StatusBar style="dark" />
      <AuthProvider>
        <RootNavigator />
      </AuthProvider>
    </SafeAreaView>
  )
}

const styles = StyleSheet.create({
  safe: { flex: 1, backgroundColor: colors.bg },
  flex: { flex: 1 },
})
