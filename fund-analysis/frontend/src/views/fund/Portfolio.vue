<template>
  <div class="page-container portfolio-page">
    <div class="page-header">
      <h2>我的组合</h2>
      <el-button type="primary" @click="showCreateDialog = true">
        <el-icon><Plus /></el-icon> 创建组合
      </el-button>
    </div>

    <!-- 组合列表 -->
    <div class="portfolio-grid" v-loading="loading">
      <div v-if="portfolios.length === 0 && !loading" class="empty-state">
        <el-empty description="还没有创建任何组合">
          <el-button type="primary" @click="showCreateDialog = true">创建第一个组合</el-button>
        </el-empty>
      </div>

      <div v-for="portfolio in portfolios" :key="portfolio.id" class="portfolio-card dark-card"
           @click="goDetail(portfolio.id)">
        <div class="card-header">
          <h3>{{ portfolio.name }}</h3>
          <el-dropdown @click.stop>
            <el-icon><MoreFilled /></el-icon>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item @click.stop="editPortfolio(portfolio)">编辑</el-dropdown-item>
                <el-dropdown-item @click.stop="handleDelete(portfolio.id)" divided>
                  <span style="color: #f56c6c">删除</span>
                </el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
        <p class="portfolio-desc">{{ portfolio.description || '暂无描述' }}</p>
        <div class="portfolio-stats">
          <div class="stat">
            <span class="stat-label">持仓基金</span>
            <span class="stat-value">{{ portfolio.fundCount }} 只</span>
          </div>
          <div class="stat">
            <span class="stat-label">总投入</span>
            <span class="stat-value">{{ formatAmount(portfolio.totalAmount) }}</span>
          </div>
          <div class="stat">
            <span class="stat-label">当前市值</span>
            <span class="stat-value">{{ formatAmount(portfolio.currentValue) }}</span>
          </div>
          <div class="stat">
            <span class="stat-label">总收益</span>
            <span class="stat-value" :class="getReturnClass(portfolio.totalReturn)">
              {{ formatReturn(portfolio.totalReturn) }}
            </span>
          </div>
        </div>
      </div>
    </div>

    <!-- 创建/编辑对话框 -->
    <el-dialog v-model="showCreateDialog" :title="editingPortfolio ? '编辑组合' : '创建组合'" width="600px">
      <el-form :model="form" label-width="100px">
        <el-form-item label="组合名称" required>
          <el-input v-model="form.name" placeholder="请输入组合名称" maxlength="50" />
        </el-form-item>
        <el-form-item label="组合描述">
          <el-input v-model="form.description" type="textarea" :rows="3" placeholder="请输入组合描述" />
        </el-form-item>
        <el-form-item label="基准指数">
          <el-select v-model="form.benchmarkCode" style="width: 100%">
            <el-option label="沪深300" value="000300" />
            <el-option label="中证500" value="000905" />
            <el-option label="创业板指" value="399006" />
            <el-option label="上证50" value="000016" />
          </el-select>
        </el-form-item>

        <el-form-item label="基金配置" required>
          <div class="fund-config">
            <div v-for="(fund, index) in form.funds" :key="index" class="fund-row">
              <el-input v-model="fund.fundCode" placeholder="基金代码" style="width: 120px"
                        @blur="lookupFund(index)" />
              <el-input v-model="fund.fundName" placeholder="基金名称" style="width: 200px" disabled />
              <el-input-number v-model="fund.weight" :min="1" :max="100" :step="5" style="width: 120px" />
              <span class="weight-unit">%</span>
              <el-button type="danger" :icon="Delete" circle size="small" @click="removeFund(index)" />
            </div>
            <div class="fund-row total-weight">
              <span>权重合计：</span>
              <span :class="{ 'weight-error': totalWeight !== 100 }">{{ totalWeight }}%</span>
              <span v-if="totalWeight !== 100" class="weight-hint">（需等于100%）</span>
            </div>
            <el-button type="primary" link @click="addFund">
              <el-icon><Plus /></el-icon> 添加基金
            </el-button>
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showCreateDialog = false">取消</el-button>
        <el-button type="primary" @click="handleSubmit" :loading="submitting"
                   :disabled="totalWeight !== 100 || !form.name">
          {{ editingPortfolio ? '保存' : '创建' }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, computed, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { Plus, Delete, MoreFilled } from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { getPortfolios, createPortfolio, updatePortfolio, deletePortfolio } from '@/api/fund'

const router = useRouter()
const loading = ref(false)
const submitting = ref(false)
const portfolios = ref([])
const showCreateDialog = ref(false)
const editingPortfolio = ref(null)

const form = ref({
  name: '',
  description: '',
  benchmarkCode: '000300',
  funds: [{ fundCode: '', fundName: '', weight: 50 }]
})

const totalWeight = computed(() => {
  return form.value.funds.reduce((sum, f) => sum + (f.weight || 0), 0)
})

function formatAmount(val) {
  if (!val || val === 0) return '¥0'
  return '¥' + Number(val).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
}

function formatReturn(val) {
  if (!val || val === 0) return '0%'
  const prefix = val > 0 ? '+' : ''
  return prefix + Number(val).toFixed(2) + '%'
}

function getReturnClass(val) {
  if (!val || val === 0) return ''
  return val > 0 ? 'return-positive' : 'return-negative'
}

async function loadPortfolios() {
  loading.value = true
  try {
    portfolios.value = await getPortfolios()
  } catch (e) {
    console.error(e)
  } finally {
    loading.value = false
  }
}

function addFund() {
  form.value.funds.push({ fundCode: '', fundName: '', weight: 10 })
}

function removeFund(index) {
  if (form.value.funds.length > 1) {
    form.value.funds.splice(index, 1)
  }
}

function lookupFund(index) {
  // TODO: 根据基金代码查找名称
}

function editPortfolio(portfolio) {
  editingPortfolio.value = portfolio
  form.value = {
    name: portfolio.name,
    description: portfolio.description || '',
    benchmarkCode: portfolio.benchmarkCode || '000300',
    funds: [{ fundCode: '', fundName: '', weight: 50 }]
  }
  showCreateDialog.value = true
}

async function handleSubmit() {
  if (!form.value.name || totalWeight.value !== 100) return
  submitting.value = true
  try {
    if (editingPortfolio.value) {
      await updatePortfolio(editingPortfolio.value.id, {
        name: form.value.name,
        description: form.value.description
      })
      ElMessage.success('组合已更新')
    } else {
      await createPortfolio(form.value)
      ElMessage.success('组合创建成功')
    }
    showCreateDialog.value = false
    editingPortfolio.value = null
    form.value = { name: '', description: '', benchmarkCode: '000300', funds: [{ fundCode: '', fundName: '', weight: 50 }] }
    loadPortfolios()
  } catch (e) {
    ElMessage.error(e.message || '操作失败')
  } finally {
    submitting.value = false
  }
}

async function handleDelete(id) {
  try {
    await ElMessageBox.confirm('确定要删除这个组合吗？', '确认删除', { type: 'warning' })
    await deletePortfolio(id)
    ElMessage.success('组合已删除')
    loadPortfolios()
  } catch (e) {
    if (e !== 'cancel') ElMessage.error('删除失败')
  }
}

function goDetail(id) {
  router.push(`/portfolios/${id}`)
}

onMounted(loadPortfolios)
</script>

<style lang="scss" scoped>
.portfolio-page {
  padding: 20px;
}

.page-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 24px;

  h2 {
    margin: 0;
    font-size: 20px;
    color: var(--el-text-color-primary);
  }
}

.portfolio-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(350px, 1fr));
  gap: 16px;
}

.portfolio-card {
  background: var(--el-bg-color-overlay);
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 12px;
  padding: 20px;
  cursor: pointer;
  transition: all 0.3s;

  &:hover {
    border-color: var(--el-color-primary);
    transform: translateY(-2px);
    box-shadow: 0 4px 12px rgba(0, 0, 0, 0.1);
  }

  .card-header {
    display: flex;
    justify-content: space-between;
    align-items: center;
    margin-bottom: 8px;

    h3 {
      margin: 0;
      font-size: 16px;
      color: var(--el-text-color-primary);
    }
  }

  .portfolio-desc {
    color: var(--el-text-color-secondary);
    font-size: 13px;
    margin-bottom: 16px;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }
}

.portfolio-stats {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 12px;

  .stat {
    .stat-label {
      display: block;
      font-size: 12px;
      color: var(--el-text-color-secondary);
      margin-bottom: 4px;
    }

    .stat-value {
      font-size: 15px;
      font-weight: 600;
      color: var(--el-text-color-primary);
      font-family: 'SF Mono', monospace;
    }
  }
}

.return-positive { color: #f56c6c; }
.return-negative { color: #67c23a; }

.fund-config {
  width: 100%;

  .fund-row {
    display: flex;
    align-items: center;
    gap: 8px;
    margin-bottom: 8px;
  }

  .weight-unit {
    color: var(--el-text-color-secondary);
    font-size: 13px;
  }

  .total-weight {
    margin-top: 12px;
    padding-top: 12px;
    border-top: 1px solid var(--el-border-color-lighter);
    font-size: 14px;
    color: var(--el-text-color-secondary);

    .weight-error {
      color: #f56c6c;
      font-weight: 600;
    }

    .weight-hint {
      color: #f56c6c;
      font-size: 12px;
    }
  }
}

.empty-state {
  grid-column: 1 / -1;
  text-align: center;
  padding: 60px 0;
}
</style>
