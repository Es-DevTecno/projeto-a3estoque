const express = require('express');
const router = express.Router();

router.get('/health', function (req, res) {
  res.json({ status: 'ok', servico: 'auth' });
});

module.exports = router;
