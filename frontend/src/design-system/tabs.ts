import type { Component } from 'vue'

export interface FluidTabItem {
  value: string
  label: string
  icon?: Component
  badge?: string | number
  disabled?: boolean
}