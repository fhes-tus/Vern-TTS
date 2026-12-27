import { createRoot } from 'react-dom/client';
import './theme/base.css';
import './app/app.css';
import { App } from './app/app';

createRoot(document.getElementById('root')!).render(<App />);
