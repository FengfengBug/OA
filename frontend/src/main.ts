import { createPinia } from 'pinia'
import { createApp } from 'vue'
import App from './App.vue'
import router from './router'
import { initTheme } from './design-system/theme'
import './design-system/tokens.css'
import './styles/base.css'

initTheme()

const app = createApp(App)

app.use(createPinia())
app.use(router)
app.mount('#app')