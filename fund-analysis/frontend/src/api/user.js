import api from './index'

export function login(data) {
  return api.post('/auth/login', data)
}

export function register(data) {
  return api.post('/auth/register', data)
}

export function getProfile() {
  return api.get('/users/profile')
}

export function updateProfile(data) {
  return api.put('/users/profile', data)
}

export function uploadAvatar(file) {
  const formData = new FormData()
  formData.append('file', file)
  return api.post('/users/avatar/upload', formData, {
    headers: { 'Content-Type': 'multipart/form-data' }
  })
}
