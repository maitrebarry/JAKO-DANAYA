import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';
// Numéro de version publié avec le site (/version.json) et inscrit dans le code :
// l'application compare les deux pour savoir qu'une mise à jour est en ligne.
var VERSION = new Date().toISOString();
var publierVersion = {
    name: 'publier-version',
    generateBundle: function () {
        this.emitFile({ type: 'asset', fileName: 'version.json', source: JSON.stringify({ version: VERSION }) });
    },
};
// https://vite.dev/config/
export default defineConfig(function (_a) {
    var mode = _a.mode;
    return ({
        plugins: [react(), publierVersion],
        define: { __VERSION__: JSON.stringify(mode === 'production' ? VERSION : '') },
        esbuild: mode === 'production'
            ? {
                drop: ['console', 'debugger'],
            }
            : undefined,
        server: {
            port: 5173,
            host: true,
        },
    });
});
