import { proxy } from '../server/gateway.js';

export default {
  fetch(request) {
    return proxy(request, process.env, fetch);
  },
};
