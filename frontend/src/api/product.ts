import axios from 'axios'
import { del, downloadExcel, get, post, put, uploadFile } from '@/utils/request'
import { readStorage, STORAGE_KEYS } from '@/utils/storage'
import type { ApiResponse, BomResult, Decimal, PageResult, Product, ProductType } from '@/types/api'

export interface ProductItem extends Product {
  categoryId?: number | null
  categoryName?: string | null
  lowStockThreshold?: Decimal | null
}

export interface ProductItemPage extends PageResult<ProductItem> {
  summary?: { totalCount: number; pagePartCount: number; pageFinishedCount: number }
}

export interface ProductQuery {
  keyword?: string
  type?: ProductType | ''
  categoryId?: number | ''
  page?: number
  pageSize?: number
}

export interface ProductCreatePayload {
  sku: string
  name: string
  type: ProductType
  unit: string
  categoryId?: number | null
  lowStockThreshold?: number | null
  imageUrl?: string | null
  defaultSupplier?: string | null
  defaultPurchasePrice?: number | null
}

export type ProductUpdatePayload = Omit<ProductCreatePayload, 'sku'>

export interface BomItemPayload {
  partProductId: number
  quantity: number
}

export interface ProductCategoryNode {
  id: number
  parentId: number | null
  name: string
  sortOrder: number
  productCount?: number
  children?: ProductCategoryNode[]
}

export interface ProductCategoryPayload {
  parentId: number | null
  name: string
  sortOrder?: number
}

export interface ProductImportError {
  row: number
  sku?: string | null
  reason: string
}

export interface ProductImportResult {
  totalRows: number
  successCount: number
  failedCount: number
  errors: ProductImportError[]
  message?: string
}

function buildFilterParams(params: Omit<ProductQuery, 'page' | 'pageSize'>) {
  return {
    ...(params.keyword?.trim() ? { keyword: params.keyword.trim() } : {}),
    ...(params.type ? { type: params.type } : {}),
    ...(params.categoryId !== '' && params.categoryId != null ? { categoryId: params.categoryId } : {})
  }
}

export const listProducts = (params: ProductQuery) =>
  get<ProductItemPage>('/products', {
    page: params.page ?? 1,
    pageSize: params.pageSize ?? 10,
    ...buildFilterParams(params)
  })

export const createProduct = (data: ProductCreatePayload) => post<ProductItem>('/products', data)

export const updateProduct = (id: number, data: ProductUpdatePayload) => put<ProductItem>(`/products/${id}`, data)

export const deleteProduct = (id: number) => del<void>(`/products/${id}`)

export const getProductBom = (id: number) => get<BomResult>(`/products/${id}/bom`)

export const saveProductBom = (id: number, items: BomItemPayload[]) =>
  put<BomResult>(`/products/${id}/bom`, { items })

export const uploadProductImage = (file: File) => uploadFile(file, 'product')

/* ---------------- V2 商品分类 ---------------- */
export const getProductCategoryTree = () => get<ProductCategoryNode[]>('/product-categories/tree')

export const createProductCategory = (data: ProductCategoryPayload) =>
  post<ProductCategoryNode>('/product-categories', data)

export const updateProductCategory = (id: number, data: ProductCategoryPayload) =>
  put<ProductCategoryNode>(`/product-categories/${id}`, data)

export const deleteProductCategory = (id: number) => del<void>(`/product-categories/${id}`)

/* ---------------- V2 Excel 模板 / 批量导入 / 导出 ---------------- */
export const downloadProductImportTemplate = () =>
  downloadExcel('/products/import-template', undefined, 'products-import-template.xlsx')

export const exportProductsExcel = (params: Omit<ProductQuery, 'page' | 'pageSize'>) =>
  downloadExcel('/products/export', buildFilterParams(params), '商品列表.xlsx')

export async function importProductsExcel(file: File): Promise<ProductImportResult> {
  const form = new FormData()
  form.append('file', file)
  const token = readStorage<string>(STORAGE_KEYS.token, '')
  const res = await axios.post<ApiResponse<ProductImportResult>>('/api/v1/products/import', form, {
    timeout: 120000,
    headers: {
      'Content-Type': 'multipart/form-data',
      ...(token ? { Authorization: `Bearer ${token}` } : {})
    },
    validateStatus: (status) => status < 500
  })
  const body = res.data
  if (!body || typeof body !== 'object') {
    throw new Error('导入接口响应格式异常')
  }
  if (body.code === 0 && body.data) {
    return {
      totalRows: body.data.totalRows ?? 0,
      successCount: body.data.successCount ?? 0,
      failedCount: body.data.failedCount ?? 0,
      errors: body.data.errors ?? []
    }
  }
  // 40003: Excel 校验失败，可能携带 errors 明细
  if (body.code === 40003 && body.data) {
    const errors = Array.isArray(body.data.errors) ? body.data.errors : []
    return {
      totalRows: body.data.totalRows ?? errors.length,
      successCount: body.data.successCount ?? 0,
      failedCount: body.data.failedCount ?? errors.length,
      errors,
      message: body.message || 'Excel 校验未通过'
    }
  }
  throw new Error(body.message || '商品批量导入失败')
}
