# Smart ERP Frontend

Vue 3 + TypeScript + Vite + Pinia + Vue Router + Tailwind CSS + Element Plus + ECharts + Lucide

```bash
npm install
npm run dev     # http://localhost:5173，/api 与 /uploads 代理到 http://127.0.0.1:8080
npm run build
```

## 业务模块接入
- 替换 `src/views/*.vue` 与 `src/views/system/*.vue` 中的占位文件即可，路由由 `src/router/modules.ts` 注册。
- 请求：`import { get, post, put, patch, del, uploadFile, downloadExcel } from '@/utils/request'`，返回值已解包为 `data`。
- 权限：`v-permission="'purchase:create'"`、`v-permission="['sales:pay','sales:ship']"`、`v-permission.all`；权限码常量见 `src/constants/permissions.ts`。
- 登录态：`useAuthStore()` 提供 `user / permissions / menus / warehouses / warehouseIds / allWarehouses / hasPermission`。
- 站点配置保存后调用 `useSiteStore().update(site)` 或 `load()` 同步品牌。
- 移动端组件：见 `src/components/mobile/README.md`。
