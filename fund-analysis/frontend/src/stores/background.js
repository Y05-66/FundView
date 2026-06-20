import { defineStore } from 'pinia'
import { ref } from 'vue'

export const BACKGROUND_THEMES = [
  {
    id: 'pure-black',
    name: '纯黑',
    bg: '#000',
    style: { background: '#000' },
    cssVars: {
      '--bg-primary': '#000',
      '--bg-surface': 'rgba(13,13,13,0.7)',
      '--bg-surface-alt': 'rgba(13,13,13,0.4)',
      '--bg-surface-hover': 'rgba(26,26,26,0.8)',
      '--bg-header': 'rgba(8,8,8,0.85)',
      '--bg-elevated': '#141414',
      '--border-primary': 'rgba(200,200,220,0.06)',
      '--border-secondary': 'rgba(200,200,220,0.08)',
      '--border-hover': 'rgba(200,200,220,0.12)',
      '--text-primary': '#e8e8f0',
      '--text-secondary': '#8b8b9e',
      '--text-dim': '#555',
      '--text-on-accent': '#e8e8f0',
      '--accent-blue': '#4f8eff',
      '--accent-purple': '#a855f7',
      '--accent-gradient': 'linear-gradient(135deg, #4f8eff 0%, #a855f7 100%)',
      '--accent-blue-rgb': '79,142,255',
      '--accent-purple-rgb': '168,85,247',
      '--tint-03': 'rgba(200,200,220,0.03)',
      '--tint-04': 'rgba(200,200,220,0.04)',
      '--tint-05': 'rgba(200,200,220,0.05)',
      '--tint-06': 'rgba(200,200,220,0.06)',
      '--tint-08': 'rgba(200,200,220,0.08)',
      '--tint-10': 'rgba(200,200,220,0.1)',
      '--tint-15': 'rgba(200,200,220,0.15)',
      '--tint-20': 'rgba(200,200,220,0.2)',
      '--scrollbar-thumb': 'rgba(200,200,220,0.15)',
      '--scrollbar-hover': 'rgba(200,200,220,0.3)'
    }
  },
  {
    id: 'deep-blue',
    name: '深蓝',
    bg: 'linear-gradient(135deg, #0a0e27 0%, #1a1a3e 50%, #0d1b2a 100%)',
    style: { background: 'linear-gradient(135deg, #0a0e27 0%, #1a1a3e 50%, #0d1b2a 100%)' },
    cssVars: {
      '--bg-primary': '#0a0e27',
      '--bg-surface': 'rgba(15,20,50,0.7)',
      '--bg-surface-alt': 'rgba(15,20,50,0.4)',
      '--bg-surface-hover': 'rgba(25,30,65,0.8)',
      '--bg-header': 'rgba(10,14,39,0.85)',
      '--bg-elevated': '#0f1530',
      '--border-primary': 'rgba(100,130,255,0.1)',
      '--border-secondary': 'rgba(100,130,255,0.14)',
      '--border-hover': 'rgba(100,130,255,0.2)',
      '--text-primary': '#c8d0f0',
      '--text-secondary': '#7888b0',
      '--text-dim': '#4a5578',
      '--text-on-accent': '#c8d0f0',
      '--accent-blue': '#5b9aff',
      '--accent-purple': '#7c6ef0',
      '--accent-gradient': 'linear-gradient(135deg, #5b9aff 0%, #7c6ef0 100%)',
      '--accent-blue-rgb': '91,154,255',
      '--accent-purple-rgb': '124,110,240',
      '--tint-03': 'rgba(100,150,255,0.04)',
      '--tint-04': 'rgba(100,150,255,0.05)',
      '--tint-05': 'rgba(100,150,255,0.06)',
      '--tint-06': 'rgba(100,150,255,0.08)',
      '--tint-08': 'rgba(100,150,255,0.1)',
      '--tint-10': 'rgba(100,150,255,0.12)',
      '--tint-15': 'rgba(100,150,255,0.18)',
      '--tint-20': 'rgba(100,150,255,0.25)',
      '--scrollbar-thumb': 'rgba(100,150,255,0.2)',
      '--scrollbar-hover': 'rgba(100,150,255,0.35)'
    }
  },
  {
    id: 'aurora',
    name: '极光',
    bg: 'linear-gradient(135deg, #0c0c1d 0%, #1a0a2e 30%, #0d1f3c 60%, #0a1628 100%)',
    style: { background: 'linear-gradient(135deg, #0c0c1d 0%, #1a0a2e 30%, #0d1f3c 60%, #0a1628 100%)' },
    cssVars: {
      '--bg-primary': '#0c0c1d',
      '--bg-surface': 'rgba(18,14,40,0.7)',
      '--bg-surface-alt': 'rgba(18,14,40,0.4)',
      '--bg-surface-hover': 'rgba(28,22,55,0.8)',
      '--bg-header': 'rgba(12,12,29,0.85)',
      '--bg-elevated': '#110e28',
      '--border-primary': 'rgba(168,85,247,0.08)',
      '--border-secondary': 'rgba(168,85,247,0.12)',
      '--border-hover': 'rgba(168,85,247,0.18)',
      '--text-primary': '#d8d0f0',
      '--text-secondary': '#8880a8',
      '--text-dim': '#554870',
      '--text-on-accent': '#d8d0f0',
      '--accent-blue': '#9b7ef8',
      '--accent-purple': '#d06af0',
      '--accent-gradient': 'linear-gradient(135deg, #9b7ef8 0%, #d06af0 100%)',
      '--accent-blue-rgb': '155,126,248',
      '--accent-purple-rgb': '208,106,240',
      '--tint-03': 'rgba(180,120,255,0.04)',
      '--tint-04': 'rgba(180,120,255,0.05)',
      '--tint-05': 'rgba(180,120,255,0.06)',
      '--tint-06': 'rgba(180,120,255,0.08)',
      '--tint-08': 'rgba(180,120,255,0.1)',
      '--tint-10': 'rgba(180,120,255,0.12)',
      '--tint-15': 'rgba(180,120,255,0.18)',
      '--tint-20': 'rgba(180,120,255,0.25)',
      '--scrollbar-thumb': 'rgba(180,120,255,0.2)',
      '--scrollbar-hover': 'rgba(180,120,255,0.35)'
    }
  },
  {
    id: 'midnight',
    name: '午夜紫',
    bg: 'linear-gradient(135deg, #0f0014 0%, #1a0025 50%, #0d001a 100%)',
    style: { background: 'linear-gradient(135deg, #0f0014 0%, #1a0025 50%, #0d001a 100%)' },
    cssVars: {
      '--bg-primary': '#0f0014',
      '--bg-surface': 'rgba(22,8,35,0.7)',
      '--bg-surface-alt': 'rgba(22,8,35,0.4)',
      '--bg-surface-hover': 'rgba(32,16,48,0.8)',
      '--bg-header': 'rgba(15,0,20,0.85)',
      '--bg-elevated': '#160a24',
      '--border-primary': 'rgba(168,85,247,0.1)',
      '--border-secondary': 'rgba(168,85,247,0.14)',
      '--border-hover': 'rgba(168,85,247,0.2)',
      '--text-primary': '#e0d0f0',
      '--text-secondary': '#9080a8',
      '--text-dim': '#5a4870',
      '--text-on-accent': '#e0d0f0',
      '--accent-blue': '#b07af7',
      '--accent-purple': '#e060d0',
      '--accent-gradient': 'linear-gradient(135deg, #b07af7 0%, #e060d0 100%)',
      '--accent-blue-rgb': '176,122,247',
      '--accent-purple-rgb': '224,96,208',
      '--tint-03': 'rgba(200,140,255,0.04)',
      '--tint-04': 'rgba(200,140,255,0.05)',
      '--tint-05': 'rgba(200,140,255,0.06)',
      '--tint-06': 'rgba(200,140,255,0.08)',
      '--tint-08': 'rgba(200,140,255,0.1)',
      '--tint-10': 'rgba(200,140,255,0.12)',
      '--tint-15': 'rgba(200,140,255,0.18)',
      '--tint-20': 'rgba(200,140,255,0.25)',
      '--scrollbar-thumb': 'rgba(200,140,255,0.2)',
      '--scrollbar-hover': 'rgba(200,140,255,0.35)'
    }
  },
  {
    id: 'dark-green',
    name: '暗绿',
    bg: 'linear-gradient(135deg, #000f0a 0%, #0a1f14 50%, #051510 100%)',
    style: { background: 'linear-gradient(135deg, #000f0a 0%, #0a1f14 50%, #051510 100%)' },
    cssVars: {
      '--bg-primary': '#000f0a',
      '--bg-surface': 'rgba(8,25,20,0.7)',
      '--bg-surface-alt': 'rgba(8,25,20,0.4)',
      '--bg-surface-hover': 'rgba(15,35,28,0.8)',
      '--bg-header': 'rgba(0,15,10,0.85)',
      '--bg-elevated': '#0a1e16',
      '--border-primary': 'rgba(34,197,94,0.08)',
      '--border-secondary': 'rgba(34,197,94,0.12)',
      '--border-hover': 'rgba(34,197,94,0.18)',
      '--text-primary': '#d0f0e0',
      '--text-secondary': '#70a888',
      '--text-dim': '#406850',
      '--text-on-accent': '#d0f0e0',
      '--accent-blue': '#3ddc84',
      '--accent-purple': '#2dd4a0',
      '--accent-gradient': 'linear-gradient(135deg, #3ddc84 0%, #2dd4a0 100%)',
      '--accent-blue-rgb': '61,220,132',
      '--accent-purple-rgb': '45,212,160',
      '--tint-03': 'rgba(80,220,140,0.04)',
      '--tint-04': 'rgba(80,220,140,0.05)',
      '--tint-05': 'rgba(80,220,140,0.06)',
      '--tint-06': 'rgba(80,220,140,0.08)',
      '--tint-08': 'rgba(80,220,140,0.1)',
      '--tint-10': 'rgba(80,220,140,0.12)',
      '--tint-15': 'rgba(80,220,140,0.18)',
      '--tint-20': 'rgba(80,220,140,0.25)',
      '--scrollbar-thumb': 'rgba(80,220,140,0.2)',
      '--scrollbar-hover': 'rgba(80,220,140,0.35)'
    }
  },
  {
    id: 'warm-dark',
    name: '暖黑',
    bg: 'linear-gradient(135deg, #12100e 0%, #1a1612 50%, #0f0d0b 100%)',
    style: { background: 'linear-gradient(135deg, #12100e 0%, #1a1612 50%, #0f0d0b 100%)' },
    cssVars: {
      '--bg-primary': '#12100e',
      '--bg-surface': 'rgba(24,20,16,0.7)',
      '--bg-surface-alt': 'rgba(24,20,16,0.4)',
      '--bg-surface-hover': 'rgba(34,28,22,0.8)',
      '--bg-header': 'rgba(18,16,14,0.85)',
      '--bg-elevated': '#1a1610',
      '--border-primary': 'rgba(200,160,100,0.08)',
      '--border-secondary': 'rgba(200,160,100,0.12)',
      '--border-hover': 'rgba(200,160,100,0.18)',
      '--text-primary': '#f0e8d8',
      '--text-secondary': '#a89880',
      '--text-dim': '#686050',
      '--text-on-accent': '#f0e8d8',
      '--accent-blue': '#f0a050',
      '--accent-purple': '#e87850',
      '--accent-gradient': 'linear-gradient(135deg, #f0a050 0%, #e87850 100%)',
      '--accent-blue-rgb': '240,160,80',
      '--accent-purple-rgb': '232,120,80',
      '--tint-03': 'rgba(220,180,120,0.04)',
      '--tint-04': 'rgba(220,180,120,0.05)',
      '--tint-05': 'rgba(220,180,120,0.06)',
      '--tint-06': 'rgba(220,180,120,0.08)',
      '--tint-08': 'rgba(220,180,120,0.1)',
      '--tint-10': 'rgba(220,180,120,0.12)',
      '--tint-15': 'rgba(220,180,120,0.18)',
      '--tint-20': 'rgba(220,180,120,0.25)',
      '--scrollbar-thumb': 'rgba(220,180,120,0.2)',
      '--scrollbar-hover': 'rgba(220,180,120,0.35)'
    }
  }
]

export const useBackgroundStore = defineStore('background', () => {
  const currentTheme = ref(localStorage.getItem('bg-theme') || 'pure-black')

  function setTheme(themeId) {
    currentTheme.value = themeId
    localStorage.setItem('bg-theme', themeId)
    applyTheme()
  }

  function applyTheme() {
    const theme = BACKGROUND_THEMES.find(t => t.id === currentTheme.value)
    if (theme) {
      document.body.style.background = theme.bg
      document.documentElement.style.background = theme.bg
      document.body.style.backgroundAttachment = 'fixed'

      // Apply CSS variables
      const root = document.documentElement
      for (const [key, value] of Object.entries(theme.cssVars)) {
        root.style.setProperty(key, value)
      }
    }
  }

  function init() {
    applyTheme()
  }

  return { currentTheme, setTheme, init }
})
