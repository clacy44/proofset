import { createBrowserRouter, Outlet, RouterProvider } from 'react-router'
import { routes } from './routes'
import { ToastProvider } from '../ui'

function Root() {
  return (
    <ToastProvider>
      <Outlet />
    </ToastProvider>
  )
}

/*
 * A data router, not a plain BrowserRouter: the leave guard (useLeaveGuard) holds a move away from unsaved work with
 * react-router's blocker, and the blocker exists only under a data router. The routes themselves are unchanged.
 */
const router = createBrowserRouter([{ element: <Root />, children: routes }])

export function App() {
  return <RouterProvider router={router} />
}
