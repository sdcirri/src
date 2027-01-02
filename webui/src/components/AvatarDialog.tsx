import { type ChangeEvent, type SubmitEvent, useEffect, useRef, useState } from 'react';

import { changeProPic } from '@/api/users.ts';

import '@/css/avatar-dialog.css';
import '@/css/forms.css';

const SIZE = 480;   // same as media.propics.resolution-px in the backend

interface AvatarDialogProps {
    onClose: () => void;
    onChanged: () => void;
}

// The backend only accepts square images: keep the centre
function drawSquare(canvas: HTMLCanvasElement, image: ImageBitmap) {
    const side = Math.min(image.width, image.height);
    const ctx = canvas.getContext('2d')!;
    ctx.fillStyle = '#ffffff';
    ctx.fillRect(0, 0, SIZE, SIZE);
    ctx.imageSmoothingQuality = 'high';
    ctx.drawImage(image, (image.width - side) / 2, (image.height - side) / 2, side, side, 0, 0, SIZE, SIZE);
}

function AvatarDialog({ onClose, onChanged }: AvatarDialogProps) {
    const dialogRef = useRef<HTMLDialogElement>(null);
    const canvasRef = useRef<HTMLCanvasElement>(null);
    const [ready, setReady] = useState(false);
    const [error, setError] = useState<string | null>(null);
    const [pending, setPending] = useState(false);

    useEffect(() => {
        const dialog = dialogRef.current!;
        if (!dialog.open) dialog.showModal();
    }, []);

    async function onFileChange(e: ChangeEvent<HTMLInputElement>) {
        const file = e.target.files?.[0];
        if (!file) return;

        setError(null);
        setReady(false);
        try {
            const image = await createImageBitmap(file);
            drawSquare(canvasRef.current!, image);
            image.close();
            setReady(true);
        } catch {
            setError('Unable to read this image');
        }
    }

    async function onSubmit(e: SubmitEvent<HTMLFormElement>) {
        e.preventDefault();
        setError(null);
        setPending(true);
        try {
            const blob = await new Promise<Blob | null>(resolve => {
                canvasRef.current!.toBlob(resolve, 'image/jpeg', 0.92);
            });
            if (!blob) throw new Error('Image encoding failed');
            await changeProPic(blob);
            onChanged();
        } catch {
            setError('Unable to change your avatar');
        } finally {
            setPending(false);
        }
    }

    return (
        <dialog ref={dialogRef} className='avatar-dialog' aria-labelledby='avatar-title' onClose={onClose}>
            <form className='form center' onSubmit={onSubmit}>
                <h4 id='avatar-title'>Change avatar</h4>
                {error && <p className='form-error' role='alert'>{error}</p>}
                <canvas ref={canvasRef} width={SIZE} height={SIZE} hidden={!ready} />
                <label htmlFor='avatar'>Image</label>
                <input id='avatar' type='file' accept='image/*' onChange={onFileChange} disabled={pending} />
                <button type='submit' disabled={!ready || pending}>Save</button>
                <button type='button' onClick={onClose} disabled={pending}>Cancel</button>
            </form>
        </dialog>
    );
}

export default AvatarDialog
