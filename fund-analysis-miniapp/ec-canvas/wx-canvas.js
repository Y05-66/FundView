export default class WxCanvas {
  constructor(ctx, canvasId, isNew, canvasNode) {
    this.ctx = ctx
    this.canvasId = canvasId
    this.isNew = isNew
    this.canvasNode = canvasNode
    this.chart = null
  }

  setChart(chart) {
    this.chart = chart
  }

  getContext(contextType) {
    if (contextType === '2d') {
      return this.ctx
    }
    return this.ctx
  }

  getBoundingClientRect() {
    return {
      top: 0,
      left: 0,
      width: this.canvasNode ? this.canvasNode.width : 0,
      height: this.canvasNode ? this.canvasNode.height : 0
    }
  }

  set width(w) {
    if (this.canvasNode) this.canvasNode.width = w
  }

  get width() {
    return this.canvasNode ? this.canvasNode.width : 0
  }

  set height(h) {
    if (this.canvasNode) this.canvasNode.height = h
  }

  get height() {
    return this.canvasNode ? this.canvasNode.height : 0
  }

  addEventListener() {}
  removeEventListener() {}
  attachEvent() {}
  detachEvent() {}
}
