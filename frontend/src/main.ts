import { createPinia } from 'pinia'
import { createApp } from 'vue'
import App from './App.vue'
import router from './router'
import { permissionDirective } from './directives/permission'
import { disposeSmoothScroll, initSmoothScroll } from './design-system/scroll'
import { initTheme } from './design-system/theme'
import 'lenis/dist/lenis.css'
import './design-system/tokens.css'
import './styles/base.css'

initTheme()
initSmoothScroll()

const app = createApp(App)

app.use(createPinia())
app.use(router)
app.directive('permission', permissionDirective)
app.mount('#app')

if (import.meta.hot) {
  import.meta.hot.dispose(() => {
    disposeSmoothScroll()
  })
}