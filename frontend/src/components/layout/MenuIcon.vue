<script setup lang="ts">
import { computed, type Component } from 'vue'
import {
  Activity, AlertTriangle, ArrowLeftRight, BadgeDollarSign, BarChart3, BookOpen, Bot, Box, Boxes, Briefcase,
  Building2, Calendar, Circle, ClipboardCheck, Cog, Cpu, CreditCard, Factory, FileText, FolderOpen, Gauge,
  House, KeyRound, Layers, LayoutTemplate, Library, LayoutGrid, Menu, Package, PackageX, RotateCcw, Scissors, ScrollText, Server, Ship, Stamp,
  Settings, ShieldCheck, ShoppingBag, ShoppingCart, SlidersHorizontal, Sparkles, TrendingUp, Truck, User,
  UserCircle2, Users, Wallet, Warehouse, Wrench
} from 'lucide-vue-next'

const props = withDefaults(defineProps<{ name?: string | null; size?: number }>(), { name: null, size: 18 })

const ICONS: Record<string, Component> = {
  // AI & Categories
  Sparkles, Bot, KeyRound, SlidersHorizontal, Cpu, Layers, Server,
  // V1
  Odometer: Gauge, DataAnalysis: BarChart3, Operation: Factory, ShoppingCart, Tools: Wrench,
  Box, Document: FileText, SetUp: Cog, ShoppingBag, Sell: Package, RefreshLeft: RotateCcw,
  User, UserFilled: Users, Menu, Setting: Settings, Goods: Boxes, House: Warehouse,
  LayoutGrid, ShieldCheck, Home: House,
  // V2
  Money: BadgeDollarSign, Switch: ArrowLeftRight, Checked: ClipboardCheck, Scissor: Scissors,
  SoldOut: PackageX, OfficeBuilding: Building2, Avatar: UserCircle2, Tickets: ScrollText,
  Wallet, CreditCard, TrendCharts: TrendingUp,
  // PMP
  Briefcase, FolderOpened: FolderOpen, Calendar, DataLine: Activity, Warning: AlertTriangle, Reading: BookOpen,
  // V10 / V11
  Van: Truck, Ship, DocumentChecked: ClipboardCheck, Stamp, Collection: Library, DataBoard: LayoutTemplate
}
const icon = computed(() => (props.name && ICONS[props.name]) || Circle)
</script>

<template>
  <component :is="icon" :size="size" :stroke-width="1.9" aria-hidden="true" />
</template>
