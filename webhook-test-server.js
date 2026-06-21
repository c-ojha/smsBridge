const http = require('http');

const PORT = 3000;

const server = http.createServer((req, res) => {
    if (req.method === 'POST' && req.url === '/webhook') {
        let body = '';
        req.on('data', chunk => body += chunk);
        req.on('end', () => {
            try {
                const data = JSON.parse(body);
                const time = new Date().toLocaleTimeString();
                console.log('\n──────────────────────────────────');
                console.log(`📨 SMS received at ${time}`);
                console.log(`   From    : ${data.sender}`);
                console.log(`   Message : ${data.body ?? data.message}`);
                console.log(`   Device  : ${data.device_id}`);
                console.log(`   Time    : ${new Date(data.timestamp).toLocaleString()}`);
                console.log('──────────────────────────────────');
            } catch (e) {
                console.log('Raw body:', body);
            }
            res.writeHead(200, { 'Content-Type': 'application/json' });
            res.end(JSON.stringify({ status: 'ok' }));
        });
    } else {
        res.writeHead(404);
        res.end();
    }
});

server.listen(PORT, () => {
    console.log(`\n✅ Webhook test server running on http://localhost:${PORT}/webhook`);
    console.log('   Waiting for SMS from SMSBridge...\n');
});
