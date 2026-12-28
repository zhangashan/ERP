<script setup lang="ts">
import { computed, type Component } from 'vue'
import {
  Activity, AlertTriangle, ArrowLeftRight, BadgeDollarSign, BarChart3, BookOpen, Box, Boxes, Briefcase,
  Building2, Calendar, Circle, ClipboardCheck, Cog, CreditCard, Factory, FileText, FolderOpen, Gauge,
  House, LayoutGrid, Menu, Package, PackageX, RotateCcw, Scissors, ScrollText, Settings, ShieldCheck,
  ShoppingBag, ShoppingCart, Sparkles, TrendingUp, User, UserCircle2, Users, Wallet, Warehouse, Wrench
} from 'lucide-vue-next'

const props = withDefaults(defineProps<{ name?: string | null; size?: number }>(), { name: null, size: 18 })

const ICONS: Record<string, Component> = {
  // V1
  Sparkles, Odometer: Gauge, DataAnalysis: BarChart3, Operation: Factory, ShoppingCart, Tools: Wrench,
  Box, Document: FileText, SetUp: Cog, ShoppingBag, Sell: Package, RefreshLeft: RotateCcw,
  User, UserFilled: Users, Menu, Setting: Settings, Goods: Boxes, House: Warehouse,
  LayoutGrid, ShieldCheck, Home: House,
  // V2
  Money: BadgeDollarSign, Switch: ArrowLeftRight, Checked: ClipboardCheck, Scissor: Scissors,
  SoldOut: PackageX, OfficeBuilding: Building2, Avatar: UserCircle2, Tickets: ScrollText,
  Wallet, CreditCard, TrendCharts: TrendingUp,
  // PMP
  Briefcase, FolderOpened: FolderOpen, Calendar, DataLine: Activity, Warning: AlertTriangle, Reading: BookOpen
}
const icon = computed(() => (props.name && ICONS[props.name]) || Circle)
</script>

<template>
  <component :is="icon" :size="size" :stroke-width="1.9" aria-hidden="true" />
</template>
