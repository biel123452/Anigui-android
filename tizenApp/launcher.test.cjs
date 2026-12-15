const test = require('node:test');
const assert = require('node:assert/strict');
const studio = require('./launcher.js');

test('builds the local Samsung URL from a private IP or the Studio address', () => {
  assert.equal(studio(' 192.168.1.3 '), 'http://192.168.1.3:8766/samsung#app');
  assert.equal(studio('http://172.31.4.20:8766/'), 'http://172.31.4.20:8766/samsung#app');
  assert.equal(studio('10.1.4.1'), 'http://10.1.4.1:8766/samsung#app');
});

test('rejects arbitrary origins, credentials, ports and misleading hostnames', () => {
  for (const address of ['192.168.1.3.evil.example', '192.168.1.3@evil.example',
    '192.168.1.3:80', '192.168.001.3', '192.168.1.2556', 'http://8.8.8.8',
    '172.32.4.1', '//192.168.1.3', 'https://192.168.1.3', 'javascript:alert(1)']) {
    assert.equal(studio(address), null, address);
  }
});
