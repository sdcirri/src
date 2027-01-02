import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import { ApiError } from '@/api/types.ts';

const { changeProPic } = vi.hoisted(() => ({ changeProPic: vi.fn() }));

vi.mock('@/api/users.ts', () => ({ changeProPic }));

import AvatarDialog from '@/components/AvatarDialog.tsx';

const FILE = new File(['image'], 'avatar.png', { type: 'image/png' });
const JPEG = new Blob(['jpeg'], { type: 'image/jpeg' });

const onClose = vi.fn();
const onChanged = vi.fn();

// jsdom implements neither modal dialogs nor image decoding and canvas
const showModal = vi.fn(function (this: HTMLDialogElement) { this.open = true; });
const createImageBitmap = vi.fn();
const toBlob = vi.fn<HTMLCanvasElement['toBlob']>();
const context = { fillRect: vi.fn(), drawImage: vi.fn() };

function bitmap(width: number, height: number) {
    return { width, height, close: vi.fn() };
}

function selectFile(files = [FILE]) {
    fireEvent.change(screen.getByLabelText('Image'), { target: { files } });
}

function save() {
    return screen.getByRole('button', { name: 'Save' });
}

async function renderWithImage() {
    createImageBitmap.mockResolvedValueOnce(bitmap(480, 480));
    render(<AvatarDialog onClose={onClose} onChanged={onChanged} />);
    selectFile();
    await waitFor(() => {
        expect(save()).toBeEnabled();
    });
}

describe('AvatarDialog', () => {
    beforeEach(() => {
        vi.clearAllMocks();
        changeProPic.mockReset();
        createImageBitmap.mockReset();
        toBlob.mockReset();
        toBlob.mockImplementation(callback => callback(JPEG));

        vi.stubGlobal('createImageBitmap', createImageBitmap);
        HTMLDialogElement.prototype.showModal = showModal;
        vi.spyOn(HTMLCanvasElement.prototype, 'getContext').mockReturnValue(context as never);
        vi.spyOn(HTMLCanvasElement.prototype, 'toBlob').mockImplementation(toBlob);
    });

    afterEach(() => {
        vi.unstubAllGlobals();
        vi.restoreAllMocks();
        Reflect.deleteProperty(HTMLDialogElement.prototype, 'showModal');
    });

    it('opens as a modal with nothing to save yet', () => {
        render(<AvatarDialog onClose={onClose} onChanged={onChanged} />);

        expect(showModal).toHaveBeenCalledOnce();
        expect(screen.getByRole('dialog', { name: 'Change avatar' })).toBeInTheDocument();
        expect(save()).toBeDisabled();
        expect(document.querySelector('canvas')).not.toBeVisible();
    });

    it.each([
        ['landscape', 3000, 2000, [500, 0, 2000, 2000]],
        ['portrait', 2000, 3000, [0, 500, 2000, 2000]],
        ['square', 100, 100, [0, 0, 100, 100]],
    ])('previews the centre of a %s image', async (_, width, height, crop) => {
        const image = bitmap(width, height);
        createImageBitmap.mockResolvedValueOnce(image);
        render(<AvatarDialog onClose={onClose} onChanged={onChanged} />);

        selectFile();

        await waitFor(() => {
            expect(save()).toBeEnabled();
        });
        expect(createImageBitmap).toHaveBeenCalledWith(FILE);
        expect(context.drawImage).toHaveBeenCalledExactlyOnceWith(image, ...crop, 0, 0, 480, 480);
        expect(image.close).toHaveBeenCalledOnce();
        expect(document.querySelector('canvas')).toBeVisible();
    });

    it('ignores an empty selection', () => {
        render(<AvatarDialog onClose={onClose} onChanged={onChanged} />);

        selectFile([]);

        expect(createImageBitmap).not.toHaveBeenCalled();
        expect(save()).toBeDisabled();
    });

    it('rejects an unreadable file, then accepts a valid one', async () => {
        await renderWithImage();
        createImageBitmap.mockRejectedValueOnce(new Error('Cannot decode'));

        selectFile();

        expect(await screen.findByText('Unable to read this image')).toBeInTheDocument();
        expect(save()).toBeDisabled();      // the previous image must not be saved by mistake
        expect(document.querySelector('canvas')).not.toBeVisible();

        createImageBitmap.mockResolvedValueOnce(bitmap(480, 480));
        selectFile();

        await waitFor(() => {
            expect(save()).toBeEnabled();
        });
        expect(screen.queryByRole('alert')).not.toBeInTheDocument();
    });

    it('uploads the preview as JPEG', async () => {
        changeProPic.mockResolvedValueOnce(undefined);
        await renderWithImage();

        fireEvent.click(save());

        await waitFor(() => {
            expect(onChanged).toHaveBeenCalledOnce();
        });
        expect(toBlob).toHaveBeenCalledWith(expect.any(Function), 'image/jpeg', expect.any(Number));
        expect(changeProPic).toHaveBeenCalledExactlyOnceWith(JPEG);
        expect(screen.queryByRole('alert')).not.toBeInTheDocument();
    });

    it('disables the controls while uploading', async () => {
        let resolve!: () => void;
        changeProPic.mockReturnValueOnce(new Promise<void>(r => { resolve = r; }));
        await renderWithImage();

        fireEvent.click(save());

        expect(save()).toBeDisabled();
        expect(screen.getByRole('button', { name: 'Cancel' })).toBeDisabled();
        expect(screen.getByLabelText('Image')).toBeDisabled();
        expect(onChanged).not.toHaveBeenCalled();

        resolve();

        await waitFor(() => {
            expect(onChanged).toHaveBeenCalledOnce();
        });
    });

    it('shows an error when the upload fails and allows a retry', async () => {
        changeProPic
            .mockRejectedValueOnce(new ApiError(500, 'Server error'))
            .mockResolvedValueOnce(undefined);
        await renderWithImage();

        fireEvent.click(save());

        expect(await screen.findByText('Unable to change your avatar')).toBeInTheDocument();
        expect(onChanged).not.toHaveBeenCalled();
        await waitFor(() => {
            expect(save()).toBeEnabled();
        });

        fireEvent.click(save());

        await waitFor(() => {
            expect(onChanged).toHaveBeenCalledOnce();
        });
        expect(screen.queryByRole('alert')).not.toBeInTheDocument();
    });

    it('shows an error when the image cannot be encoded', async () => {
        toBlob.mockImplementation(callback => callback(null));
        await renderWithImage();

        fireEvent.click(save());

        expect(await screen.findByText('Unable to change your avatar')).toBeInTheDocument();
        expect(changeProPic).not.toHaveBeenCalled();
        expect(onChanged).not.toHaveBeenCalled();
    });

    it('closes without uploading when Cancel is clicked', async () => {
        await renderWithImage();

        fireEvent.click(screen.getByRole('button', { name: 'Cancel' }));

        expect(onClose).toHaveBeenCalledOnce();
        expect(changeProPic).not.toHaveBeenCalled();
    });

    it('notifies the parent when the browser closes the dialog, e.g. with Esc', () => {
        render(<AvatarDialog onClose={onClose} onChanged={onChanged} />);

        fireEvent(screen.getByRole('dialog'), new Event('close'));

        expect(onClose).toHaveBeenCalledOnce();
    });
});
