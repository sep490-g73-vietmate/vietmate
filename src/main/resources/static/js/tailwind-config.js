// Shared Tailwind design tokens of the VietMate mockups (Google Stitch, DESIGN.md).
// Loaded after the Tailwind CDN script in templates/layout/head.html.
tailwind.config = {
    "darkMode":  "class",
    "theme":  {
                  "extend":  {
                                 "colors":  {
                                                "tertiary-fixed-dim":  "#ffb3ad",
                                                "background":  "#f7f9fb",
                                                "surface-container-low":  "#f2f4f6",
                                                "outline-variant":  "#c3c6d7",
                                                "surface-container":  "#eceef0",
                                                "on-secondary-container":  "#5c647a",
                                                "surface-bright":  "#f7f9fb",
                                                "tertiary-fixed":  "#ffdad7",
                                                "inverse-on-surface":  "#eff1f3",
                                                "error":  "#ba1a1a",
                                                "on-secondary-fixed":  "#131b2e",
                                                "on-background":  "#191c1e",
                                                "on-tertiary-fixed-variant":  "#930013",
                                                "on-primary-fixed-variant":  "#003ea8",
                                                "surface":  "#f7f9fb",
                                                "surface-tint":  "#0053db",
                                                "secondary":  "#565e74",
                                                "on-primary":  "#ffffff",
                                                "secondary-fixed-dim":  "#bec6e0",
                                                "primary-fixed":  "#dbe1ff",
                                                "error-container":  "#ffdad6",
                                                "tertiary":  "#ab0b1c",
                                                "on-error":  "#ffffff",
                                                "primary":  "#004ac6",
                                                "surface-container-high":  "#e6e8ea",
                                                "surface-variant":  "#e0e3e5",
                                                "secondary-container":  "#dae2fd",
                                                "on-secondary":  "#ffffff",
                                                "on-tertiary-container":  "#ffecea",
                                                "outline":  "#737686",
                                                "on-surface":  "#191c1e",
                                                "on-tertiary-fixed":  "#410004",
                                                "surface-container-highest":  "#e0e3e5",
                                                "on-surface-variant":  "#434655",
                                                "inverse-primary":  "#b4c5ff",
                                                "on-secondary-fixed-variant":  "#3f465c",
                                                "inverse-surface":  "#2d3133",
                                                "primary-fixed-dim":  "#b4c5ff",
                                                "on-error-container":  "#93000a",
                                                "surface-dim":  "#d8dadc",
                                                "tertiary-container":  "#cf2c30",
                                                "on-primary-container":  "#eeefff",
                                                "on-tertiary":  "#ffffff",
                                                "on-primary-fixed":  "#00174b",
                                                "surface-container-lowest":  "#ffffff",
                                                "secondary-fixed":  "#dae2fd",
                                                "primary-container":  "#2563eb"
                                            },
                                 "borderRadius":  {
                                                      "DEFAULT":  "0.25rem",
                                                      "lg":  "0.5rem",
                                                      "xl":  "0.75rem",
                                                      "full":  "9999px"
                                                  },
                                 "spacing":  {
                                                 "margin":  "2rem",
                                                 "space-sm":  "0.5rem",
                                                 "space-xs":  "0.25rem",
                                                 "space-md":  "1rem",
                                                 "space-xl":  "2rem",
                                                 "gutter":  "1.5rem",
                                                 "space-lg":  "1.5rem"
                                             },
                                 "fontFamily":  {
                                                    "body-lg":  [
                                                                    "Be Vietnam Pro"
                                                                ],
                                                    "display-lg":  [
                                                                       "Be Vietnam Pro"
                                                                   ],
                                                    "label-md":  [
                                                                     "Be Vietnam Pro"
                                                                 ],
                                                    "label-sm":  [
                                                                     "Be Vietnam Pro"
                                                                 ],
                                                    "body-sm":  [
                                                                    "Be Vietnam Pro"
                                                                ],
                                                    "headline-sm":  [
                                                                        "Be Vietnam Pro"
                                                                    ],
                                                    "headline-md":  [
                                                                        "Be Vietnam Pro"
                                                                    ],
                                                    "label-lg":  [
                                                                     "Be Vietnam Pro"
                                                                 ],
                                                    "title-md":  [
                                                                     "Be Vietnam Pro"
                                                                 ],
                                                    "body-md":  [
                                                                    "Be Vietnam Pro"
                                                                ],
                                                    "headline-lg":  [
                                                                        "Be Vietnam Pro"
                                                                    ]
                                                },
                                 "fontSize":  {
                                                  "body-lg":  [
                                                                  "18px",
                                                                  {
                                                                      "lineHeight":  "28px",
                                                                      "fontWeight":  "400"
                                                                  }
                                                              ],
                                                  "display-lg":  [
                                                                     "48px",
                                                                     {
                                                                         "lineHeight":  "56px",
                                                                         "letterSpacing":  "-0.02em",
                                                                         "fontWeight":  "700"
                                                                     }
                                                                 ],
                                                  "label-md":  [
                                                                   "12px",
                                                                   {
                                                                       "lineHeight":  "16px",
                                                                       "letterSpacing":  "0.02em",
                                                                       "fontWeight":  "500"
                                                                   }
                                                               ],
                                                  "label-sm":  [
                                                                   "11px",
                                                                   {
                                                                       "lineHeight":  "14px",
                                                                       "letterSpacing":  "0.04em",
                                                                       "fontWeight":  "600"
                                                                   }
                                                               ],
                                                  "body-sm":  [
                                                                  "13px",
                                                                  {
                                                                      "lineHeight":  "18px",
                                                                      "fontWeight":  "400"
                                                                  }
                                                              ],
                                                  "headline-sm":  [
                                                                      "20px",
                                                                      {
                                                                          "lineHeight":  "28px",
                                                                          "letterSpacing":  "-0.005em",
                                                                          "fontWeight":  "600"
                                                                      }
                                                                  ],
                                                  "headline-md":  [
                                                                      "24px",
                                                                      {
                                                                          "lineHeight":  "32px",
                                                                          "letterSpacing":  "-0.01em",
                                                                          "fontWeight":  "600"
                                                                      }
                                                                  ],
                                                  "label-lg":  [
                                                                   "14px",
                                                                   {
                                                                       "lineHeight":  "20px",
                                                                       "fontWeight":  "500"
                                                                   }
                                                               ],
                                                  "title-md":  [
                                                                   "16px",
                                                                   {
                                                                       "lineHeight":  "24px",
                                                                       "fontWeight":  "600"
                                                                   }
                                                               ],
                                                  "body-md":  [
                                                                  "15px",
                                                                  {
                                                                      "lineHeight":  "22px",
                                                                      "fontWeight":  "400"
                                                                  }
                                                              ],
                                                  "headline-lg":  [
                                                                      "32px",
                                                                      {
                                                                          "lineHeight":  "40px",
                                                                          "letterSpacing":  "-0.015em",
                                                                          "fontWeight":  "600"
                                                                      }
                                                                  ]
                                              }
                             }
              }
};
