import { api } from './api'
import { buildOrderAnnounceText } from './orderAnnounce'

const SOUND_STORAGE_KEY = 'kds_sound_enabled'
const ALERT_MP3 = '/sounds/tinhtinh.mp3'

let currentAudio = null
let currentFinish = null
let audioCtx = null
let draining = false
let activeJob = null
let kdsActive = false
let qrUnlocked = false
const queue = []

function unlock() {
  try {
    const AudioContext = window.AudioContext || window.webkitAudioContext
    if (AudioContext) {
      if (!audioCtx) audioCtx = new AudioContext()
      if (audioCtx.state === 'suspended') audioCtx.resume()
    }
  } catch {
    // ignore
  }
}

function stopCurrentAudio() {
  if (currentAudio) {
    currentAudio.onended = null
    currentAudio.onerror = null
    currentAudio.pause()
    currentAudio.src = ''
    currentAudio = null
  }
  const finish = currentFinish
  finish?.()
}

function stop(channel = 'kds') {
  for (let i = queue.length - 1; i >= 0; i -= 1) {
    if (queue[i].channel === channel) queue.splice(i, 1)
  }
  if (activeJob?.channel !== channel) return
  activeJob.cancelled = true
  stopCurrentAudio()
  try {
    window.speechSynthesis?.cancel()
  } catch {
    // ignore
  }
}

function playChime() {
  try {
    const AudioContext = window.AudioContext || window.webkitAudioContext
    if (!AudioContext) return
    if (!audioCtx) audioCtx = new AudioContext()
    if (audioCtx.state === 'suspended') audioCtx.resume()
    const ctx = audioCtx
    const now = ctx.currentTime

    const beep = (freq, start, duration, volume) => {
      const osc = ctx.createOscillator()
      const gain = ctx.createGain()
      osc.type = 'sine'
      osc.frequency.setValueAtTime(freq, now + start)
      gain.gain.setValueAtTime(0.0001, now + start)
      gain.gain.exponentialRampToValueAtTime(volume, now + start + 0.02)
      gain.gain.exponentialRampToValueAtTime(0.0001, now + start + duration)
      osc.connect(gain)
      gain.connect(ctx.destination)
      osc.start(now + start)
      osc.stop(now + start + duration + 0.05)
    }

    beep(880, 0, 0.35, 0.28)
    beep(1175, 0.14, 0.45, 0.32)
  } catch (err) {
    console.warn('AudioContext play error:', err)
  }
}

function splitVietnameseChunks(text, maxLen = 170) {
  const clean = String(text).replace(/\s+/g, ' ').trim()
  if (!clean) return []
  if (clean.length <= maxLen) return [clean]

  const parts = []
  let rest = clean
  while (rest.length > maxLen) {
    const window = rest.slice(0, maxLen)
    let cut = window.lastIndexOf('. ')
    if (cut < 40) cut = window.lastIndexOf(', ')
    if (cut < 40) cut = window.lastIndexOf(' ')
    if (cut < 40) cut = maxLen
    const end = cut < maxLen && rest[cut] === '.' ? cut + 1 : cut
    parts.push(rest.slice(0, end).trim())
    rest = rest.slice(end).trim()
  }
  if (rest) parts.push(rest)
  return parts
}

function playAudioUrl(url, { playbackRate = 1 } = {}) {
  return new Promise((resolve, reject) => {
    const audio = new Audio(url)
    audio.playbackRate = playbackRate
    currentAudio = audio
    const done = (error) => {
      if (currentFinish !== done) return
      currentFinish = null
      if (currentAudio === audio) currentAudio = null
      audio.onended = null
      audio.onerror = null
      if (error) reject(error)
      else resolve()
    }
    currentFinish = done
    audio.onended = () => done()
    audio.onerror = () => done(new Error('audio-playback-error'))
    audio.play().catch(error => done(error))
  })
}

async function playAlertMp3() {
  try {
    await playAudioUrl(`${ALERT_MP3}?v=1`)
  } catch {
    playChime()
    await wait(400)
  }
}

function wait(ms) {
  return new Promise(resolve => setTimeout(resolve, ms))
}

async function speakWithGoogle(text, job) {
  const blob = await api.get('/tts', {
    params: { text },
    responseType: 'blob',
    skipErrorToast: true,
  })
  if (job.cancelled) return
  if (!blob || blob.size < 100) {
    throw new Error('tts-empty')
  }
  const url = URL.createObjectURL(blob)
  try {
    await playAudioUrl(url, { playbackRate: 1.5 })
  } finally {
    URL.revokeObjectURL(url)
  }
}

function speakWithBrowser(text) {
  return new Promise((resolve, reject) => {
    if (!window.speechSynthesis) {
      reject(new Error('no-speech-synthesis'))
      return
    }
    const utterance = new SpeechSynthesisUtterance(text)
    utterance.lang = 'vi-VN'
    utterance.rate = 1.5
    utterance.pitch = 1
    utterance.volume = 1
    const done = error => {
      if (currentFinish !== done) return
      currentFinish = null
      utterance.onend = null
      utterance.onerror = null
      if (error) reject(error)
      else resolve()
    }
    currentFinish = done
    utterance.onend = () => done()
    utterance.onerror = () => done(new Error('browser-tts-error'))
    window.speechSynthesis.speak(utterance)
  })
}

async function playJob(job) {
  const { text, playAlert } = job
  const chunks = splitVietnameseChunks(text)
  if (playAlert) await playAlertMp3()
  for (const chunk of chunks) {
    if (job.cancelled) return
    try {
      await speakWithGoogle(chunk, job)
    } catch {
      if (job.cancelled) return
      await speakWithBrowser(chunk)
    }
  }
}

async function drain() {
  if (draining) return
  draining = true
  let next = queue.findIndex(job => job.channel !== 'qr' || qrUnlocked)
  while (next !== -1) {
    const [job] = queue.splice(next, 1)
    activeJob = job
    unlock()
    try {
      await playJob(job)
    } catch (err) {
      if (!job.cancelled) {
        console.warn('Cannot speak Vietnamese announcement:', err)
        playChime()
      }
    } finally {
      activeJob = null
    }
    if (queue.length) await wait(250)
    next = queue.findIndex(queued => queued.channel !== 'qr' || qrUnlocked)
  }
  draining = false
}

function enqueue(text, { playAlert = false, replaceReminders = false } = {}) {
  if (!kdsActive || !text || typeof window === 'undefined' || !getSoundEnabled()) return
  if (replaceReminders || playAlert) {
    for (let i = queue.length - 1; i >= 0; i -= 1) {
      if (queue[i].kind === 'reminder') queue.splice(i, 1)
    }
  }
  if (queue.some(job => job.channel === 'kds' && job.text === text)) return
  queue.push({ text, playAlert, kind: replaceReminders ? 'reminder' : 'announce', channel: 'kds' })
  drain()
}

function announceQrOrder(tableName) {
  if (!tableName) return
  const text = `${tableName} có đơn mới`
  if (queue.some(job => job.channel === 'qr' && job.text === text)) return
  if (activeJob?.channel === 'qr' && activeJob.text === text && !activeJob.cancelled) return
  queue.push({ text, playAlert: true, channel: 'qr' })
  drain()
}

function unlockQrAnnouncements() {
  qrUnlocked = true
  unlock()
  drain()
}

function speakText(text, options = {}) {
  enqueue(text, options)
}

function countItems(items = []) {
  return items.reduce((sum, item) => sum + (item.quantity || 1), 0) || 1
}

function announceNewOrder({ tableName, itemCount, items } = {}) {
  if ((!items || items.length === 0) && itemCount) {
    enqueue(`Có đơn mới. ${tableName || 'Có bàn'}. ${itemCount} món.`, { playAlert: true })
    return
  }
  enqueue(buildOrderAnnounceText({ tableName, items }, 'new'), { playAlert: true })
}

function announcePendingQueue(groups = []) {
  if (!groups.length || draining || queue.some(job => job.channel === 'kds') || !kdsActive || !getSoundEnabled()) return false
  const text = groups.map(group => buildOrderAnnounceText(group, 'pending')).join(' ')
  enqueue(text, { playAlert: true, replaceReminders: true })
  return true
}

function remindPending(orderCount, itemCount) {
  const orders = Number(orderCount) || 0
  const dishes = Number(itemCount) || 0
  if (!orders && !dishes) return
  if (draining || queue.some(job => job.channel === 'kds')) return
  enqueue(
    `Nhắc nhở. Còn ${orders} đơn, ${dishes} món đang chờ pha chế.`,
    { playAlert: true, replaceReminders: true }
  )
}

function setKdsActive(active) {
  kdsActive = Boolean(active)
  if (!kdsActive) stop()
}

function getSoundEnabled() {
  if (typeof window === 'undefined') return true
  const saved = localStorage.getItem(SOUND_STORAGE_KEY)
  return saved !== null ? JSON.parse(saved) : true
}

function setSoundEnabled(enabled) {
  if (typeof window === 'undefined') return
  localStorage.setItem(SOUND_STORAGE_KEY, JSON.stringify(enabled))
  if (!enabled) stop()
}

export const audioService = {
  playChime,
  speakText,
  announceNewOrder,
  announceQrOrder,
  unlockQrAnnouncements,
  stopQrAnnouncements: () => stop('qr'),
  announcePendingQueue,
  remindPending,
  getSoundEnabled,
  setSoundEnabled,
  setKdsActive,
  unlock,
  stop,
}
