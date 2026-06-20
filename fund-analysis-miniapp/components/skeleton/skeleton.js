/**
 * 骨架屏加载组件
 *
 * <p>用于页面加载时显示占位内容，提升用户体验。</p>
 *
 * <p>支持的骨架类型：</p>
 * <ul>
 *   <li>card - 卡片骨架（标题 + 多行内容）</li>
 *   <li>list - 列表骨架（头像 + 标题 + 描述）</li>
 *   <li>table - 表格骨架（表头 + 多行单元格）</li>
 *   <li>fund-card - 基金卡片骨架（名称 + 多个指标）</li>
 * </ul>
 *
 * @property {String} type - 骨架类型
 * @property {Number} rows - 显示行数（默认3）
 * @property {Number} columns - 表格列数（默认4，仅 type=table 时有效）
 */
Component({
  properties: {
    /** 骨架类型：card | list | table | fund-card */
    type: {
      type: String,
      value: 'card'
    },
    /** 显示行数 */
    rows: {
      type: Number,
      value: 3
    },
    /** 表格列数（仅 type=table 时有效） */
    columns: {
      type: Number,
      value: 4
    }
  }
})
