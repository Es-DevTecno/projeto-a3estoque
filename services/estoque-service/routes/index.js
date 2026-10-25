const os = require('os');
const express = require('express');
const router = express.Router();

router.get('/health', function (req, res) {
  res.json({ status: 'ok', servico: 'estoque', instancia: os.hostname() });
});

module.exports = router;
