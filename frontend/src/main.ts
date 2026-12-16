import { i18n } from './i18n';
import { initTheme } from './theme';
import './assets/fonts/ui-fonts.css';
import { createApp } from 'vue';
import { createRouter, createWebHashHistory } from 'vue-router';

import App from './App.vue';
import { known, landing, pages } from './auth/access';
import { session, signedIn } from './auth/session';

import './style.css';

const Empty = { render: () => null };
const router = createRouter({
  history: createWebHashHistory(),
  sensitive: true,
  strict: true,
  routes: [
    { path: '/', component: Empty },
    { path: '/auth/login', component: Empty },
    { path: '/account', component: Empty },
    { path: '/403', name: 'forbidden', component: Empty },
    ...pages.map((page) => ({
      path: page.path,
      component: page.component,
      props: 'props' in page ? page.props : undefined,
    })),
    { path: '/:pathMatch(.*)*', name: 'missing', component: Empty },
  ],
});

router.beforeEach((to) => {
  if (!signedIn.value && to.path !== '/auth/login') {
    const redirect = to.path === '/account' || known(to.path) ? to.path : undefined;
    return { path: '/auth/login', query: { redirect }, replace: true };
  }
  // On a hard refresh App waits for a fresh IAM context before mounting any view.
  if (!session.value) return;
  if (known(to.path) && !session.value.links.some((link) => link.path === to.path)) return '/403';
  if (to.path === '/' || to.path === '/auth/login') {
    return landing(to.query.redirect, session.value.links);
  }
});

initTheme();
createApp(App).use(i18n).use(router).mount('#app');
