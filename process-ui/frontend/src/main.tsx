import React from 'react';
import ReactDOM from 'react-dom/client';
import App from './App';
import './styles.css';

// Точка входа Vite (design.md §7.2): ReactDOM.createRoot в #root.
ReactDOM.createRoot(document.getElementById('root')!).render(
  <React.StrictMode>
    <App />
  </React.StrictMode>,
);
