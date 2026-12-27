// r72 item 44: the one function Yumeiro needs from Sucrase (MIT): TypeScript types removed, nothing else changed.
const { transform } = require("sucrase");
globalThis.__seaStripTypes = function (source) {
  return transform(String(source), { transforms: ["typescript"], disableESTransforms: true }).code;
};
