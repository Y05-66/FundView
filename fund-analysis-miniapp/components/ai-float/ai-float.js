const systemInfo = wx.getSystemInfoSync()

Component({
  data: {
    isActive: false,
    isDragging: false,
    btnSide: 'right', // 'left' or 'right'
    btnX: 0,
    btnY: 0,
    // 拖动内部状态（不触发渲染）
    _startX: 0,
    _startY: 0,
    _startBtnX: 0,
    _startBtnY: 0,
    _moved: false,
    _hideTimer: null
  },

  lifetimes: {
    attached() {
      // 初始化位置：右侧，底部
      const screenWidth = systemInfo.windowWidth
      const screenHeight = systemInfo.windowHeight
      this.setData({
        btnX: screenWidth - 36, // 右侧半隐藏
        btnY: screenHeight - 160
      })

      // 3秒后自动隐藏
      this.data._hideTimer = setTimeout(() => {
        if (!this.data.isActive && !this.data.isDragging) {
          this.setData({ isActive: false })
        }
      }, 3000)
    },
    detached() {
      if (this.data._hideTimer) {
        clearTimeout(this.data._hideTimer)
      }
    }
  },

  methods: {
    onTouchStart(e) {
      const touch = e.touches[0]
      if (this.data._hideTimer) {
        clearTimeout(this.data._hideTimer)
      }
      this.setData({
        isActive: true,
        _startX: touch.clientX,
        _startY: touch.clientY,
        _startBtnX: this.data.btnX,
        _startBtnY: this.data.btnY,
        _moved: false
      })
    },

    onTouchMove(e) {
      const touch = e.touches[0]
      const dx = touch.clientX - this.data._startX
      const dy = touch.clientY - this.data._startY

      // 累计移动超过 5px 才进入拖动模式，避免误触
      if (!this.data.isDragging && Math.abs(dx) + Math.abs(dy) > 5) {
        this.setData({ isDragging: true, _moved: true })
      }

      if (!this.data.isDragging) return

      const screenWidth = systemInfo.windowWidth
      const screenHeight = systemInfo.windowHeight
      // 基于拖动起点计算新位置
      const newX = this.data._startBtnX + dx
      const newY = this.data._startBtnY + dy

      // 垂直方向限制在屏幕内
      const clampedY = Math.max(0, Math.min(screenHeight - 100, newY))

      // 手指超过屏幕中线则切换到对应一侧
      const side = touch.clientX < screenWidth / 2 ? 'left' : 'right'

      this.setData({
        btnX: newX,
        btnY: clampedY,
        btnSide: side
      })
    },

    onTouchEnd(e) {
      const wasDragging = this.data.isDragging
      const screenWidth = systemInfo.windowWidth

      if (wasDragging) {
        // 松手后吸附到对应边缘，CSS transition 产生平滑动画
        const targetX = this.data.btnSide === 'left' ? -30 : screenWidth - 36
        this.setData({
          isDragging: false,
          btnX: targetX
        })
      } else {
        // 没有拖动 = 点击，导航到 AI 聊天页面
        this.goAiChat()
      }

      // 2秒后自动半隐藏
      this.data._hideTimer = setTimeout(() => {
        this.setData({ isActive: false })
      }, 2000)
    },

    // 导航到 AI 聊天页面（仅在非拖动时触发）
    goAiChat() {
      if (this.data._moved) return
      wx.navigateTo({
        url: '/pages/ai-chat/ai-chat'
      })
    }
  }
})
