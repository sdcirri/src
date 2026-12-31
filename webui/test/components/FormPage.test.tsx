import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

vi.mock('@alerix/m3-loading-indicator/react', () => ({
    M3LoadingIndicator: () => <div role='status'>Loading</div>,
}));

import FormPage from '@/components/FormPage.tsx';

const onSubmit = vi.fn<(data: FormData) => Promise<string | null>>();

function renderForm() {
    render(
        <FormPage title='Test form' onSubmit={onSubmit}>
            {pending => <>
                <label htmlFor='name'>Name</label>
                <input id='name' type='text' name='name' />
                <button type='submit' disabled={pending}>Send</button>
            </>}
        </FormPage>
    );
}

function form() {
    return document.querySelector('#login-form')!;
}

function submit() {
    fireEvent.click(screen.getByRole('button', { name: 'Send' }));
}

function endAnimation(element: Element) {
    fireEvent(element, new Event('webkitAnimationEnd', { bubbles: true }));
}

describe('FormPage', () => {
    beforeEach(() => {
        onSubmit.mockReset();
        vi.stubGlobal('requestAnimationFrame', (callback: FrameRequestCallback) => {
            callback(0);
            return 0;
        });
    });

    afterEach(() => {
        vi.unstubAllGlobals();
    });

    it('renders the title and its children', () => {
        renderForm();

        expect(screen.getByRole('heading', { name: 'Test form' })).toBeInTheDocument();
        expect(screen.getByLabelText('Name')).toBeInTheDocument();
        expect(screen.getByRole('button', { name: 'Send' })).toBeEnabled();
        expect(screen.queryByRole('status')).not.toBeInTheDocument();
        expect(form()).not.toHaveClass('form-shake');
    });

    it('passes the form data to onSubmit without reloading the page', async () => {
        onSubmit.mockResolvedValueOnce(null);
        renderForm();
        fireEvent.change(screen.getByLabelText('Name'), { target: { value: 'tester' } });

        const notPrevented = fireEvent.submit(form());

        expect(notPrevented).toBe(false);
        expect(onSubmit).toHaveBeenCalledOnce();
        expect(onSubmit.mock.calls[0][0].get('name')).toBe('tester');
        await waitFor(() => {
            expect(screen.queryByRole('status')).not.toBeInTheDocument();
        });
    });

    it('is pending until onSubmit succeeds, then shows no error', async () => {
        let resolve!: (message: string | null) => void;
        onSubmit.mockReturnValueOnce(new Promise(r => { resolve = r; }));
        renderForm();

        submit();

        expect(screen.getByRole('button', { name: 'Send' })).toBeDisabled();
        expect(screen.getByRole('status')).toBeInTheDocument();

        resolve(null);

        await waitFor(() => {
            expect(screen.getByRole('button', { name: 'Send' })).toBeEnabled();
        });
        expect(screen.queryByRole('status')).not.toBeInTheDocument();
        expect(document.querySelector('.form-error')).not.toBeInTheDocument();
        expect(form()).not.toHaveClass('form-shake');
    });

    it('shows the returned error, shakes and keeps the typed values', async () => {
        onSubmit.mockResolvedValueOnce('Something is wrong');
        renderForm();
        fireEvent.change(screen.getByLabelText('Name'), { target: { value: 'tester' } });

        submit();

        expect(await screen.findByText('Something is wrong')).toHaveClass('form-error');
        expect(form()).toHaveClass('form-shake');
        expect(screen.getByRole('button', { name: 'Send' })).toBeEnabled();
        expect(screen.queryByRole('status')).not.toBeInTheDocument();
        expect(screen.getByLabelText('Name')).toHaveValue('tester');
    });

    it('clears the error on a new attempt and shakes again if it fails', async () => {
        let resolve!: (message: string | null) => void;
        onSubmit
            .mockResolvedValueOnce('First error')
            .mockReturnValueOnce(new Promise(r => { resolve = r; }));
        renderForm();
        submit();
        await screen.findByText('First error');

        submit();

        expect(screen.queryByText('First error')).not.toBeInTheDocument();
        expect(form()).not.toHaveClass('form-shake');

        resolve('Second error');

        expect(await screen.findByText('Second error')).toBeInTheDocument();
        expect(form()).toHaveClass('form-shake');
    });

    it('stops shaking only when its own animation ends', async () => {
        onSubmit.mockResolvedValueOnce('Something is wrong');
        renderForm();
        submit();
        await screen.findByText('Something is wrong');

        endAnimation(screen.getByLabelText('Name'));
        expect(form()).toHaveClass('form-shake');

        endAnimation(form());
        expect(form()).not.toHaveClass('form-shake');
        expect(screen.getByText('Something is wrong')).toBeInTheDocument();
    });
});
