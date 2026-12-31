import { type ReactNode, type SubmitEvent, useState } from 'react';

import { M3LoadingIndicator } from '@alerix/m3-loading-indicator/react';

import '@/css/forms.css';
import '@/css/main.css';

interface FormPageProps {
    title: string;
    onSubmit: (data: FormData) => Promise<string | null>;
    children: (pending: boolean) => ReactNode;
}

function FormPage({ title, onSubmit, children }: FormPageProps) {
    const [error, setError] = useState<string | null>(null);
    const [shake, setShake] = useState(false);
    const [pending, setPending] = useState(false);

    async function handleSubmit(e: SubmitEvent<HTMLFormElement>) {
        e.preventDefault();
        const data = new FormData(e.currentTarget);

        setError(null);
        setShake(false);
        setPending(true);
        try {
            const message = await onSubmit(data);
            if (message !== null) {
                setError(message);
                requestAnimationFrame(() => setShake(true));
            }
        } finally {
            setPending(false);
        }
    }

    return (
        <div id='root-container' className='center'>
            <form
                id='login-form'
                className={shake ? 'form center form-shake' : 'form center'}
                onSubmit={handleSubmit}
                onAnimationEnd={(e) => { if (e.target === e.currentTarget) setShake(false); }}
            >
                <h4>{title}</h4>
                {error && <p className='form-error'>{error}</p>}
                {children(pending)}
                {pending && <M3LoadingIndicator size={128} className='spinner' />}
            </form>
        </div>
    )
}

export default FormPage
