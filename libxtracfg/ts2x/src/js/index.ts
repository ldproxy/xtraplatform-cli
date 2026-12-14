import { Definition, DefinitionOrBoolean } from "typescript-json-schema";

import {
  validationKeywordsBoolean,
  validationKeywordsString,
} from "../json-schema/index.ts";

export const generateJsValidators = (
  schema: Definition,
  name: string,
  fileName: string = "validate"
) => {
  const code = generateValidators(schema);

  return {
    name,
    files: [{ path: `${fileName}.ts`, content: code }],
  };
};

const generateValidators = (schema: Definition) => {
  const definitions = schema.definitions || {};

  let code = `
import { Ajv, ValidateFunction } from "ajv";

const schema = ${JSON.stringify(schema, null, 2)};

const ajv = new Ajv();
ajv.addSchema(schema);
  `;

  for (const keyword of validationKeywordsBoolean) {
    code += `
ajv.addKeyword({keyword: "${keyword}", type: "boolean"});`;
  }
  for (const keyword of validationKeywordsString) {
    code += `
ajv.addKeyword({keyword: "${keyword}", type: "string"});`;
  }

  code += `

const validate = (
  validator: ValidateFunction,
  data: any,
  type: string = "object"
) => {
  const valid = validator(data);

  if (!valid) {
    const message = "not a valid " + type;
    const cause: string[] = [];

    for (const error of validator.errors || []) {
      if (error.keyword === "additionalProperties") {
        cause.push(
          \`unexpected property '\${error.params.additionalProperty}' in \${
            error.instancePath || "root"
          }\`
        );
      } else {
        cause.push(JSON.stringify(error, null, 2));
      }
    }

    throw new Error(message, { cause });
  }
};

const getSchema = (ref: string): ValidateFunction => {
  const schema = ajv.getSchema(ref);

  if (!schema) {
    throw new Error(\`schema not found: \${ref}\`);
  }

  return schema;
};

const validators: { [key: string]: ValidateFunction } = {
  `;

  for (const [ns, entries] of Object.entries(definitions)) {
    for (const [key, def] of Object.entries(entries)) {
      code += `
  '${ns}/${key}': getSchema("#/definitions/${ns}/${key}"),
        `;
    }
  }

  code += `
};

        `;

  for (const [ns, entries] of Object.entries(definitions)) {
    for (const [key, def] of Object.entries(entries)) {
      code += `
export const ${validatorName(ns, key)} = (data: any) => validate(validators['${ns}/${key}'], data, '${ns}.${key}');
              `;
    }
  }

  code += generateCommandValidator(schema, "Command");

  return code;
};

const validatorName = (ns: string, key: string) =>
  `validate${ns}${key.replaceAll(".", "")}`;

const generateCommandValidator = (schema: Definition, ns: string) => {
  const entries = namespaceEntries(schema, ns);
  const discriminator = entries.find(([, def]) => def.discriminator)?.[1]
    .discriminator;

  if (!discriminator) {
    return "";
  }

  let code = `
export const validate${ns} = (data: any) => {
  switch (data?.${discriminator}) {`;

  for (const [key, def] of entries) {
    const value = constValue(schema, def.properties?.[discriminator]);
    if (value === undefined) {
      continue;
    }
    code += `
    case "${value}":
      ${validatorName(ns, key)}(data);
      return;`;
  }

  code += `
  }

  throw new Error("invalid ${ns}");
};
`;

  return code;
};

const namespaceEntries = (schema: Definition, ns: string) =>
  Object.entries(schema.definitions?.[ns] || {});

const constValue = (schema: Definition, property?: DefinitionOrBoolean) => {
  if (typeof property !== "object") {
    return undefined;
  }
  if (!property.$ref) {
    return property.const;
  }
  const [ns, key] = property.$ref.replace("#/definitions/", "").split("/");
  const target = namespaceEntries(schema, ns).find(([k]) => k === key)?.[1];

  return typeof target === "object" ? target.const : undefined;
};
