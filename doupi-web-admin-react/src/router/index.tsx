import React, { Suspense } from 'react';
import { RouteObject, useRoutes, Navigate } from 'react-router-dom';
import { Spin } from 'antd';
import BasicLayout from '../layouts/BasicLayout';
import { lazyWithRetry } from '../utils/lazyWithRetry';

const Login = lazyWithRetry(() => import('../pages/login'));
const Dashboard = lazyWithRetry(() => import('../pages/dashboard'));
const NotFound = lazyWithRetry(() => import('../pages/404'));
const ScreenPage = lazyWithRetry(() => import('../pages/screen'));
const CelebrationScreen = lazyWithRetry(() => import('../pages/screen/celebration'));
const EduMaterialReport = lazyWithRetry(() => import('../pages/edu/material/report'));

const CmsConfig = lazyWithRetry(() => import('../pages/cms/config'));
const CmsArticle = lazyWithRetry(() => import('../pages/cms/article'));
const CmsTeacher = lazyWithRetry(() => import('../pages/cms/teacher'));
const CmsFacility = lazyWithRetry(() => import('../pages/cms/facility'));
const CmsBanner = lazyWithRetry(() => import('../pages/cms/banner'));
const CmsFaq = lazyWithRetry(() => import('../pages/cms/faq'));
const CmsBuilder = lazyWithRetry(() => import('../pages/cms/builder'));
const CmsGlobal = lazyWithRetry(() => import('../pages/cms/global'));
const UserProfile = lazyWithRetry(() => import('../pages/system/user/profile'));

export const constantRoutes: RouteObject[] = [
  {
    path: '/login',
    element: <Suspense fallback={<Spin size="large" className="global-spin" />}><Login /></Suspense>
  },
  {
    path: '/screen',
    element: <Suspense fallback={<Spin size="large" className="global-spin" />}><ScreenPage /></Suspense>
  },
  {
    path: '/screen/celebration',
    element: <Suspense fallback={<Spin size="large" className="global-spin" />}><CelebrationScreen /></Suspense>
  },
  {
    path: '/celebration',
    element: <Navigate to="/screen/celebration" replace />
  },
  {
    path: '/dashboard',
    element: <Navigate to="/" replace />
  },
  {
    path: '/',
    element: <BasicLayout />,
    children: [
      {
        path: '',
        element: <Suspense fallback={<Spin size="large" className="global-spin" />}><Dashboard /></Suspense>
      },
      {
        path: 'dashboard',
        element: <Suspense fallback={<Spin size="large" className="global-spin" />}><Dashboard /></Suspense>
      },
      {
        path: 'edu/record',
        element: <Navigate to="/print/record" replace />
      },
      {
        path: 'edu/record/index',
        element: <Navigate to="/print/record" replace />
      },
      {
        path: 'edu/report',
        element: <Navigate to="/print/report" replace />
      },
      {
        path: 'edu/report/index',
        element: <Navigate to="/print/report" replace />
      },
      {
        path: 'print/record/index',
        element: <Navigate to="/print/record" replace />
      },
      {
        path: 'print/report/index',
        element: <Navigate to="/print/report" replace />
      },
      {
        path: 'edu/materialReport',
        element: <Suspense fallback={<Spin size="large" className="global-spin" />}><EduMaterialReport /></Suspense>
      },
      {
        path: 'edu/material/report',
        element: <Suspense fallback={<Spin size="large" className="global-spin" />}><EduMaterialReport /></Suspense>
      },
      // 官网CMS独立功能模块路由
      {
        path: 'cms/config',
        element: <Suspense fallback={<Spin size="large" className="global-spin" />}><CmsConfig /></Suspense>
      },
      {
        path: 'cms/article',
        element: <Suspense fallback={<Spin size="large" className="global-spin" />}><CmsArticle /></Suspense>
      },
      {
        path: 'cms/teacher',
        element: <Suspense fallback={<Spin size="large" className="global-spin" />}><CmsTeacher /></Suspense>
      },
      {
        path: 'cms/facility',
        element: <Suspense fallback={<Spin size="large" className="global-spin" />}><CmsFacility /></Suspense>
      },
      {
        path: 'cms/banner',
        element: <Suspense fallback={<Spin size="large" className="global-spin" />}><CmsBanner /></Suspense>
      },
      {
        path: 'cms/faq',
        element: <Suspense fallback={<Spin size="large" className="global-spin" />}><CmsFaq /></Suspense>
      },
      {
        path: 'cms/builder',
        element: <Suspense fallback={<Spin size="large" className="global-spin" />}><CmsBuilder /></Suspense>
      },
      {
        path: 'cms/global',
        element: <Suspense fallback={<Spin size="large" className="global-spin" />}><CmsGlobal /></Suspense>
      },
      {
        path: 'user/profile',
        element: <Suspense fallback={<Spin size="large" className="global-spin" />}><UserProfile /></Suspense>
      },
      {
        path: 'system/user/profile',
        element: <Suspense fallback={<Spin size="large" className="global-spin" />}><UserProfile /></Suspense>
      }
    ]
  },
  {
    path: '*',
    element: <Suspense fallback={<Spin size="large" className="global-spin" />}><NotFound /></Suspense>
  }
];

// Helper to merge dynamic routes with constant routes
export const mergeRoutes = (dynamicRoutes: RouteObject[]): RouteObject[] => {
  const routes = [...constantRoutes];
  const layoutRoute = routes.find(r => r.path === '/');
  
  if (layoutRoute && layoutRoute.children) {
    layoutRoute.children = [...layoutRoute.children, ...dynamicRoutes];
  }
  
  return routes;
};

const RouterComponent: React.FC<{ routes: RouteObject[] }> = ({ routes }) => {
  const element = useRoutes(routes);
  return <>{element}</>;
};

export default RouterComponent;
