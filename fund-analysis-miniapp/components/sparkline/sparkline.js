/**
 * 迷你走势图组件
 *
 * <p>使用 Canvas 绘制迷你折线图，用于在基金卡片中显示短期净值走势。</p>
 *
 * <p>功能特性：</p>
 * <ul>
 *   <li>自动判断涨跌颜色（涨红跌绿）</li>
 *   <li>渐变填充效果</li>
 *   <li>支持自定义尺寸和颜色</li>
 *   <li>响应式更新：数据变化时自动重绘</li>
 * </ul>
 *
 * @property {Array} data - 数值数组（如最近7天净值）
 * @property {Number} width - 图表宽度（像素，默认80）
 * @property {Number} height - 图表高度（像素，默认30）
 * @property {String} color - 自定义颜色（空则自动判断涨跌）
 */
Component({
  properties: {
    /** 组件标识，用于区分多个 sparkline 实例 */
    sparkId: {
      type: String,
      value: ''
    },
    /** 数值数组，至少需要2个数据点 */
    data: {
      type: Array,
      value: []
    },
    /** 图表宽度（像素） */
    width: {
      type: Number,
      value: 80
    },
    /** 图表高度（像素） */
    height: {
      type: Number,
      value: 30
    },
    /** 自定义线条颜色，空字符串表示自动判断涨跌 */
    color: {
      type: String,
      value: ''
    }
  },

  observers: {
    /**
     * 监听数据变化，自动重绘图表
     */
    'data': function(data) {
      if (data && data.length > 1) {
        this.draw()
      }
    }
  },

  lifetimes: {
    /**
     * 组件就绪后，如果有数据则立即绘制
     */
    ready() {
      if (this.data && this.data.data && this.data.data.length > 1) {
        this.draw()
      }
    }
  },

  methods: {
    /**
     * 绘制迷你走势图
     *
     * <p>绘制流程：</p>
     * <ol>
     *   <li>获取 Canvas 节点和上下文</li>
     *   <li>设置高 DPI 适配</li>
     *   <li>计算数据范围和点坐标</li>
     *   <li>绘制渐变填充区域</li>
     *   <li>绘制折线</li>
     * </ol>
     */
    draw() {
      const { data, width, height, color } = this.data
      if (!data || data.length < 2) return

      const query = this.createSelectorQuery()
      query.select('#sparkline_' + this.data.sparkId)
        .fields({ node: true, size: true })
        .exec((res) => {
          if (!res || !res[0] || !res[0].node) return

          const canvas = res[0].node
          const ctx = canvas.getContext('2d')

          // 设置高 DPI 适配，确保在高分屏上清晰显示
          const dpr = wx.getSystemInfoSync().pixelRatio
          canvas.width = width * dpr
          canvas.height = height * dpr
          ctx.scale(dpr, dpr)

          // 计算数据范围，用于归一化坐标
          const values = data.map(Number)
          const min = Math.min(...values)
          const max = Math.max(...values)
          const range = max - min || 1

          // 计算每个数据点的坐标
          // padding 防止线条贴边
          const padding = 2
          const points = values.map((v, i) => ({
            x: padding + (i / (values.length - 1)) * (width - padding * 2),
            y: padding + (1 - (v - min) / range) * (height - padding * 2)
          }))

          // 判断涨跌：比较首尾值
          const isUp = values[values.length - 1] >= values[0]
          const lineColor = color || (isUp ? '#f5222d' : '#52c41a')
          const fillColor = isUp ? 'rgba(245, 34, 45, 0.2)' : 'rgba(82, 196, 26, 0.2)'

          // 绘制渐变填充：从线条到底部的渐变效果
          const gradient = ctx.createLinearGradient(0, 0, 0, height)
          gradient.addColorStop(0, fillColor)
          gradient.addColorStop(1, 'rgba(0, 0, 0, 0)')

          ctx.beginPath()
          ctx.moveTo(points[0].x, points[0].y)
          for (let i = 1; i < points.length; i++) {
            ctx.lineTo(points[i].x, points[i].y)
          }
          ctx.lineTo(points[points.length - 1].x, height)
          ctx.lineTo(points[0].x, height)
          ctx.closePath()
          ctx.fillStyle = gradient
          ctx.fill()

          // 绘制折线
          ctx.beginPath()
          ctx.moveTo(points[0].x, points[0].y)
          for (let i = 1; i < points.length; i++) {
            ctx.lineTo(points[i].x, points[i].y)
          }
          ctx.strokeStyle = lineColor
          ctx.lineWidth = 1.5
          ctx.stroke()
        })
    }
  }
})
