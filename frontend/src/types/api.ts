export interface ApiResponse<T = unknown> {
  code: number
  message: string
  data: T
}

export interface PageResult<T> {
  list: T[]
  total: number
  page: number
  pageSize: number
}

export interface PageQuery {
  page?: number
  pageSize?: number
  sortBy?: string
  sortOrder?: 'asc' | 'desc'
}

export type Decimal = number | string

export interface WarehouseOption {
  id: number
  name: string
}

export interface UserInfo {
  id: number
  username: string
  displayName: string
  roleId?: number
  roleCode: string
  roleName: string
  totpEnabled: boolean
  warehouseIds?: number[]
  allWarehouses?: boolean
  warehouses?: WarehouseOption[]
}

export interface LoginResult {
  requires2fa: boolean
  accessToken?: string
  tempToken?: string
  expiresIn: number
  user?: UserInfo
}

/** 1=目录 2=菜单页面 3=按钮权限 */
export type MenuType = 1 | 2 | 3

export interface MenuNode {
  id: number
  parentId: number | null
  type: MenuType
  name: string
  path: string | null
  component: string | null
  permission: string | null
  icon: string | null
  sort: number
  children?: MenuNode[]
}

export interface MeResult {
  user: UserInfo
  permissions: string[]
  menus: MenuNode[]
  aiEnabled: boolean
}

export interface SiteSettings {
  siteLogo: string
  siteFavicon: string
  siteName: string
  siteShortName: string
  companyName: string
  contactEmail: string
  siteDescription: string
  loginTitle: string
  loginFeatureTags: string[]
  loginDescription: string
  copyright: string
  aiEnabled: boolean
}

export interface TwoFactorSetup {
  secret: string
  otpauthUrl: string
  qrCodeDataUrl?: string
}

export interface SalesTrendPoint {
  date: string
  amount: Decimal
  orderCount: number
}

export interface DashboardSummary {
  todayDate: string
  todaySalesAmount: Decimal
  todayOrderCount: number
  lowStockProductCount: number
  lowStockThreshold: Decimal
  totalProductCount: number
  sevenDaysSalesTotal: Decimal
  salesTrend: SalesTrendPoint[]
}

export type ProductType = 'PART' | 'FINISHED'

export interface Product {
  id: number
  sku: string
  name: string
  type: ProductType
  unit: string
  imageUrl?: string | null
  defaultSupplier?: string | null
  defaultPurchasePrice?: Decimal | null
  bomPartCount?: number
  isReferenced?: boolean
  createdAt?: string
}

export interface ProductPage extends PageResult<Product> {
  summary?: { totalCount: number; pagePartCount: number; pageFinishedCount: number }
}

export interface BomResult {
  finishedProduct: Product
  items: { id: number; partProductId: number; sku: string; name: string; unit: string; quantity: Decimal }[]
}

export interface EligibleSaleItem {
  salesOrderItemId: number
  productId: number
  sku: string
  productName: string
  shippedQty: Decimal
  returnedQty: Decimal
  returnableQty: Decimal
}

export interface EligibleSale {
  id?: number
  salesOrderId?: number
  orderNo?: string
  salesOrderNo?: string
  customerName?: string
  items?: EligibleSaleItem[]
}

export interface DashboardTodoCounts {
  draftPurchases?: number
  pendingShipSales?: number
  unpaidReceivables?: number
  unpaidPayables?: number
}

export interface TopSellingProduct {
  productId: number
  sku: string
  name: string
  salesQty: Decimal
  salesAmount: Decimal
}

export interface LowStockItem {
  warehouseId: number
  warehouseName: string
  productId: number
  sku: string
  name: string
  availableStock: Decimal
  threshold: Decimal
}

export interface DashboardV2Overview {
  monthSalesAmount?: Decimal
  monthEstGrossProfit?: Decimal
  monthGrossMarginPct?: Decimal
  todoCounts?: DashboardTodoCounts
  topSellingProducts?: TopSellingProduct[]
  lowStockItems?: LowStockItem[]
}
