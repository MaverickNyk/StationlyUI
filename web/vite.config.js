import { defineConfig } from 'vite';
import { readdirSync } from 'node:fs';

const linePages = Object.fromEntries(readdirSync('src/static/lines', { withFileTypes: true })
    .filter((d) => d.isDirectory())
    .map((d) => [`line-${d.name}`, `src/static/lines/${d.name}/index.html`]));

const stationPages = Object.fromEntries(readdirSync('src/static/stations', { withFileTypes: true })
    .filter((d) => d.isDirectory())
    .map((d) => [`station-${d.name}`, `src/static/stations/${d.name}/index.html`]));

const trailingSlashRedirect = {
    name: 'trailing-slash-redirect',
    configureServer(server) {
        server.middlewares.use((req, res, next) => {
            if (req.url === '/privacy' || req.url === '/terms' || req.url === '/support' || req.url === '/help' || req.url === '/developers' || req.url === '/lines' || req.url === '/status' || req.url === '/strikes' || req.url === '/strikes/dates' || req.url === '/strikes/alternatives' || req.url === '/strikes/travel-advice' || req.url === '/christmas' || req.url === '/airports' || req.url === '/night-tube' || req.url === '/weekend' || req.url === '/fares' || req.url === '/stations' || req.url === '/mobile/app/android' || req.url === '/mobile/app/ios') {
                res.writeHead(301, { Location: req.url + '/' });
                res.end();
                return;
            }
            if (req.url === '/christmas-travel' || req.url === '/christmas-travel/' || req.url === '/festive-travel' || req.url === '/festive-travel/' || req.url === '/new-year' || req.url === '/new-year/') {
                res.writeHead(301, { Location: '/christmas/' });
                res.end();
                return;
            }
            if (req.url === '/tube-strikes' || req.url === '/tube-strikes/' || req.url === '/tfl-strikes' || req.url === '/tfl-strikes/') {
                res.writeHead(301, { Location: '/strikes/' });
                res.end();
                return;
            }
            if (req.url === '/strike-dates' || req.url === '/strike-dates/') {
                res.writeHead(301, { Location: '/strikes/dates/' });
                res.end();
                return;
            }
            if (req.url === '/disruptions' || req.url === '/disruptions/' || req.url === '/closures' || req.url === '/closures/') {
                res.writeHead(301, { Location: '/status/' });
                res.end();
                return;
            }
            next();
        });
    }
};

export default defineConfig({
    plugins: [trailingSlashRedirect],
    root: 'src/static',
    build: {
        outDir: '../../build/dist',
        emptyOutDir: true,
        cssCodeSplit: false,
        rollupOptions: {
            input: {
                main: 'src/static/index.html',
                privacy: 'src/static/privacy/index.html',
                terms: 'src/static/terms/index.html',
                support: 'src/static/support/index.html',
                androidRedirect: 'src/static/mobile/app/android/index.html',
                iosRedirect: 'src/static/mobile/app/ios/index.html',
                help: 'src/static/help/index.html',
                developers: 'src/static/developers/index.html',
                lines: 'src/static/lines/index.html',
                status: 'src/static/status/index.html',
                strikes: 'src/static/strikes/index.html',
                strikesDates: 'src/static/strikes/dates/index.html',
                strikesAlternatives: 'src/static/strikes/alternatives/index.html',
                strikesTravelAdvice: 'src/static/strikes/travel-advice/index.html',
                christmas: 'src/static/christmas/index.html',
                airports: 'src/static/airports/index.html',
                nightTube: 'src/static/night-tube/index.html',
                weekend: 'src/static/weekend/index.html',
                fares: 'src/static/fares/index.html',
                stations: 'src/static/stations/index.html',
                notFound: 'src/static/404.html',
                ...linePages,
                ...stationPages,
            },
            output: {
                // Content-hashed JS so a new deploy never serves stale cached code.
                entryFileNames: 'js/[name]-[hash].js',
                chunkFileNames: 'js/[name]-[hash].js',
                // Hash CSS + content images so changes cache-bust under the server's
                // immutable asset caching. Keep brand/icon files (logo, favicon) on
                // STABLE names because the web manifest references them by fixed path.
                assetFileNames: (assetInfo) => {
                    const name = assetInfo.name || '';
                    if (/stationly_logo|favicon/.test(name)) {
                        return 'assets/[name][extname]';
                    }
                    return 'assets/[name]-[hash][extname]';
                },
            }
        }
    },
    server: {
        port: 3000,
        open: true,
        proxy: {
            '/api': {
                target: process.env.VITE_API_TARGET || 'https://staging-api.stationly.co.uk',
                changeOrigin: true,
            }
        }
    }
});
